import { getDataDir, getDb, hasDatabase, syncDeviceId, transaction } from '../db'
import { assertSyncUrl, loadSyncConfig } from './config'
import { applyRemote, bootstrapPending, collectPending, type SentClock } from './store'

let current: Promise<void> | null = null
let timer: NodeJS.Timeout | null = null
let interval: NodeJS.Timeout | null = null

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

export async function syncOnce(): Promise<void> {
  if (current) return current
  current = runSync().finally(() => {
    current = null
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
    const body = transaction((database) => {
      bootstrapPending(database)
      const pending = collectPending(database, deviceId)
      for (const task of pending.tasks) sent.set(`task:${task.id}`, task.updatedAt)
      for (const tag of pending.tags) sent.set(`tag:${tag.id}`, tag.updatedAt)
      for (const view of pending.views) sent.set(`view:${view.id}`, view.updatedAt)
      return pending
    })
    const response = await postSync(config.serverUrl, config.token, body)
    transaction((database) => {
      applyRemote(database, response, deviceId, sent)
      database
        .prepare("INSERT OR REPLACE INTO meta (key, value) VALUES ('sync_last_ok', ?)")
        .run(String(Date.now()))
      database.prepare("DELETE FROM meta WHERE key = 'sync_last_error'").run()
    })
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

/** 本地写入后约 2 秒推一次。没有 sync.json 时不做任何事。 */
export function notifyLocalChange(): void {
  if (!hasDatabase()) return
  if (!loadSyncConfig(getDataDir())) return
  if (timer) clearTimeout(timer)
  timer = setTimeout(() => {
    timer = null
    void syncOnce()
  }, 2000)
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
  void syncOnce()
}

export function stopSyncSchedule(): void {
  if (timer) clearTimeout(timer)
  if (interval) clearInterval(interval)
  timer = null
  interval = null
}
