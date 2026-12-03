import { getDataDir, getDb, hasDatabase, syncDeviceId, transaction } from '../db'
import { assertSyncUrl, loadSyncConfig } from './config'
import { broadcast } from '../windows'
import {
  applyRemote,
  collectPending,
  markBaselinePulled,
  prepareBaselinePull,
  type SentClock
} from './store'

let current: Promise<void> | null = null
let again = false
let timer: NodeJS.Timeout | null = null
let interval: NodeJS.Timeout | null = null
let watchAbort: AbortController | null = null
let watchStopped = true

function rememberError(message: string): void {
  if (!hasDatabase()) return
  try {
    getDb()
      .prepare("INSERT OR REPLACE INTO meta (key, value) VALUES ('sync_last_error', ?)")
      .run(message.slice(0, 500))
  } catch {
    /* 退出阶段库已关 */
  }
}

export interface SyncStatus {
  configured: boolean
  lastOk: number | null
  error: string | null
}

export function readSyncStatus(): SyncStatus {
  const configured = Boolean(loadSyncConfig(getDataDir()))
  if (!hasDatabase()) return { configured, lastOk: null, error: null }
  const database = getDb()
  const ok = database.prepare("SELECT value FROM meta WHERE key = 'sync_last_ok'").get() as
    | { value?: string }
    | undefined
  const err = database.prepare("SELECT value FROM meta WHERE key = 'sync_last_error'").get() as
    | { value?: string }
    | undefined
  const lastOk = ok?.value ? Number(ok.value) : null
  return {
    configured,
    lastOk: lastOk !== null && Number.isFinite(lastOk) ? lastOk : null,
    error: err?.value ?? null
  }
}

export function syncOnce(): Promise<void> {
  if (current) {
    again = true
    return current
  }
  current = runSync().finally(() => {
    current = null
    if (again) {
      again = false
      void syncOnce()
    }
  })
  return current
}

async function runSync(): Promise<void> {
  const dataDir = getDataDir()
  const config = loadSyncConfig(dataDir)
  if (!config || !hasDatabase()) return
  try {
    assertSyncUrl(config.serverUrl)
    const deviceId = syncDeviceId(getDb())
    const sent: SentClock = new Map()
    const baseline = transaction((database) => prepareBaselinePull(database))
    const body = transaction((database) => {
      const pending = collectPending(database, deviceId)
      if (!baseline) {
        for (const task of pending.tasks) sent.set(`task:${task.id}`, task.updatedAt)
        for (const tag of pending.tags) sent.set(`tag:${tag.id}`, tag.updatedAt)
        for (const view of pending.views) sent.set(`view:${view.id}`, view.updatedAt)
      }
      return baseline ? { ...pending, tasks: [], tags: [], views: [] } : pending
    })
    const response = await postSync(config.serverUrl, config.token, body)
    transaction((database) => {
      applyRemote(database, response, deviceId, sent, baseline)
      if (baseline) markBaselinePulled(database)
      database
        .prepare("INSERT OR REPLACE INTO meta (key, value) VALUES ('sync_last_ok', ?)")
        .run(String(Date.now()))
      database.prepare("DELETE FROM meta WHERE key = 'sync_last_error'").run()
    })
    broadcast('tasks:changed')
  } catch (error) {
    const message = error instanceof Error ? error.message : '同步失败'
    rememberError(message)
  }
}

async function postSync(
  serverUrl: string,
  token: string,
  body: unknown
): Promise<import('../../shared/syncEngine').SyncResponse> {
  const response = await fetch(`${serverUrl}/v1/sync`, {
    method: 'POST',
    headers: {
      authorization: `Bearer ${token}`,
      'content-type': 'application/json'
    },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(20_000)
  })
  if (!response.ok) {
    throw new Error(`同步失败（${response.status}）`)
  }
  return (await response.json()) as import('../../shared/syncEngine').SyncResponse
}

/** 本地写入后约 300 毫秒推一次。没有 sync.json 时不做任何事。 */
export function notifyLocalChange(): void {
  if (!hasDatabase()) return
  if (!loadSyncConfig(getDataDir())) return
  if (timer) clearTimeout(timer)
  timer = setTimeout(() => {
    timer = null
    void syncOnce()
  }, 300)
  timer.unref?.()
}

export function onAppFocus(): void {
  void syncOnce()
}

export function startSyncSchedule(): void {
  if (interval) return
  interval = setInterval(() => {
    void syncOnce()
  }, 60_000)
  interval.unref?.()
  watchStopped = false
  void watchLoop()
  void syncOnce()
}

export function stopSyncSchedule(): void {
  watchStopped = true
  watchAbort?.abort()
  watchAbort = null
  if (timer) clearTimeout(timer)
  if (interval) clearInterval(interval)
  timer = null
  interval = null
}

async function watchLoop(): Promise<void> {
  while (!watchStopped) {
    const config = loadSyncConfig(getDataDir())
    if (!config || !hasDatabase()) {
      await sleep(5_000)
      continue
    }
    try {
      assertSyncUrl(config.serverUrl)
      watchAbort = new AbortController()
      const response = await fetch(`${config.serverUrl}/v1/watch`, {
        headers: { authorization: `Bearer ${config.token}` },
        signal: watchAbort.signal
      })
      if (!response.ok || !response.body) throw new Error(`监听失败（${response.status}）`)
      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      while (!watchStopped) {
        const chunk = await reader.read()
        if (chunk.done) break
        buffer += decoder.decode(chunk.value, { stream: true })
        let newline = buffer.indexOf('\n')
        while (newline >= 0) {
          const line = buffer.slice(0, newline).trim()
          buffer = buffer.slice(newline + 1)
          newline = buffer.indexOf('\n')
          if (!line.startsWith('{')) continue
          void syncOnce()
        }
      }
    } catch {
      /* 断线后重连 */
    }
    if (!watchStopped) await sleep(2_000)
  }
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => {
    const timer = setTimeout(resolve, ms)
    timer.unref?.()
  })
}
