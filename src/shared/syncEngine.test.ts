import { createServer, type Server } from 'node:http'
import type { AddressInfo } from 'node:net'
import { afterEach, describe, expect, it } from 'vitest'
import {
  CLOCK_SKEW_MS,
  MemorySyncStore,
  applySync,
  type SyncRequest,
  type TaskDoc
} from './syncEngine'
import { createSyncHttpServer } from '../../sync-server/src/http'
import { SCHEMA_SQL } from '../../sync-server/src/schema'

const NOW = 1_700_000_000_000

function task(partial: Partial<TaskDoc> & Pick<TaskDoc, 'id' | 'updatedAt'>): TaskDoc {
  return {
    title: partial.title ?? '任务',
    note: partial.note ?? '',
    status: partial.status ?? 0,
    priority: partial.priority ?? 0,
    dueAt: partial.dueAt ?? null,
    createdAt: partial.createdAt ?? partial.updatedAt,
    completedAt: partial.completedAt ?? null,
    sortOrder: partial.sortOrder ?? 0,
    deletedAt: partial.deletedAt ?? null,
    projectId: partial.projectId ?? null,
    tagIds: partial.tagIds ?? [],
    links: partial.links ?? [],
    deviceId: partial.deviceId ?? 'device-a',
    id: partial.id,
    updatedAt: partial.updatedAt
  }
}

function request(partial: Partial<SyncRequest> & Pick<SyncRequest, 'deviceId'>): SyncRequest {
  return {
    deviceId: partial.deviceId,
    cursor: partial.cursor ?? 0,
    tasks: partial.tasks,
    tags: partial.tags,
    views: partial.views
  }
}

describe('applySync', () => {
  it('空推送保持游标 0', async () => {
    const store = new MemorySyncStore()
    const response = await applySync(store, request({ deviceId: 'device-a' }), NOW)
    expect(response).toEqual({ cursor: 0, tasks: [], tags: [], views: [] })
  })

  it('新任务写入后，另一台从 0 能拉到', async () => {
    const store = new MemorySyncStore()
    const first = await applySync(
      store,
      request({
        deviceId: 'device-a',
        tasks: [task({ id: 't1', updatedAt: NOW - 1000, links: [{ id: 'l1', kind: 'url', target: 'https://a.example', display: 'A', sortOrder: 0 }] })]
      }),
      NOW
    )
    expect(first.cursor).toBe(1)
    expect(first.tasks[0]?.links.map((link) => link.target)).toEqual(['https://a.example'])

    const second = await applySync(store, request({ deviceId: 'device-b', cursor: 0 }), NOW)
    expect(second.tasks.map((item) => item.id)).toEqual(['t1'])
  })

  it('更旧的修改被拒绝，响应仍带回服务器版本', async () => {
    const store = new MemorySyncStore()
    await applySync(
      store,
      request({ deviceId: 'device-a', tasks: [task({ id: 't1', title: '新', updatedAt: NOW })] }),
      NOW
    )
    const rejected = await applySync(
      store,
      request({
        deviceId: 'device-b',
        cursor: 1,
        tasks: [task({ id: 't1', title: '旧', updatedAt: NOW - 5000 })]
      }),
      NOW
    )
    expect(rejected.cursor).toBe(1)
    expect(rejected.tasks).toHaveLength(1)
    expect(rejected.tasks[0]).toMatchObject({ title: '新', deviceId: 'device-a' })
  })

  it('更新的修改覆盖旧记录，并替换链接', async () => {
    const store = new MemorySyncStore()
    await applySync(
      store,
      request({
        deviceId: 'device-a',
        tasks: [
          task({
            id: 't1',
            updatedAt: NOW - 1000,
            links: [{ id: 'l1', kind: 'url', target: 'https://old.example', display: '', sortOrder: 0 }]
          })
        ]
      }),
      NOW
    )
    const next = await applySync(
      store,
      request({
        deviceId: 'device-b',
        cursor: 1,
        tasks: [
          task({
            id: 't1',
            title: '改过',
            updatedAt: NOW,
            links: [{ id: 'l2', kind: 'file', target: '/Users/me/a.txt', display: 'a', sortOrder: 0 }]
          })
        ]
      }),
      NOW
    )
    expect(next.tasks[0]).toMatchObject({ title: '改过', deviceId: 'device-b' })
    expect(next.tasks[0]?.links.map((link) => link.id)).toEqual(['l2'])
  })

  it('同一毫秒按 deviceId 字典序决定胜负', async () => {
    const store = new MemorySyncStore()
    await applySync(
      store,
      request({ deviceId: 'device-m', tasks: [task({ id: 't1', title: 'M', updatedAt: NOW })] }),
      NOW
    )
    const lower = await applySync(
      store,
      request({
        deviceId: 'device-a',
        cursor: 1,
        tasks: [task({ id: 't1', title: 'A', updatedAt: NOW })]
      }),
      NOW
    )
    expect(lower.tasks[0]?.title).toBe('M')

    const higher = await applySync(
      store,
      request({
        deviceId: 'device-z',
        cursor: 1,
        tasks: [task({ id: 't1', title: 'Z', updatedAt: NOW })]
      }),
      NOW
    )
    expect(higher.tasks[0]?.title).toBe('Z')
    expect(higher.cursor).toBeGreaterThan(1)
  })

  it('墓碑阻止更旧的修改把任务复活', async () => {
    const store = new MemorySyncStore()
    await applySync(
      store,
      request({ deviceId: 'device-a', tasks: [task({ id: 't1', updatedAt: NOW - 2000 })] }),
      NOW
    )
    await applySync(
      store,
      request({
        deviceId: 'device-a',
        tasks: [task({ id: 't1', updatedAt: NOW - 1000, deletedAt: NOW - 1000 })]
      }),
      NOW
    )
    const stale = await applySync(
      store,
      request({
        deviceId: 'device-b',
        cursor: 0,
        tasks: [task({ id: 't1', title: '复活', updatedAt: NOW - 1500 })]
      }),
      NOW
    )
    expect(stale.tasks.find((item) => item.id === 't1')?.deletedAt).toBe(NOW - 1000)
  })

  it('删除之后更新的修改可以按时间赢回来', async () => {
    const store = new MemorySyncStore()
    await applySync(
      store,
      request({
        deviceId: 'device-a',
        tasks: [task({ id: 't1', updatedAt: NOW - 1000, deletedAt: NOW - 1000 })]
      }),
      NOW
    )
    const revived = await applySync(
      store,
      request({
        deviceId: 'device-b',
        cursor: 1,
        tasks: [task({ id: 't1', title: '还在', updatedAt: NOW, deletedAt: null })]
      }),
      NOW
    )
    expect(revived.tasks[0]).toMatchObject({ title: '还在', deletedAt: null })
  })

  it('快过服务器 5 分钟的时间会被夹到当前时间，不能靠未来时间永远赢', async () => {
    const store = new MemorySyncStore()
    await applySync(
      store,
      request({ deviceId: 'device-z', tasks: [task({ id: 't1', title: '现在', updatedAt: NOW })] }),
      NOW
    )
    const future = await applySync(
      store,
      request({
        deviceId: 'device-a',
        cursor: 1,
        tasks: [task({ id: 't1', title: '未来', updatedAt: NOW + CLOCK_SKEW_MS + 60_000 })]
      }),
      NOW
    )
    expect(future.tasks[0]?.title).toBe('现在')
  })

  it('标签墓碑会返回给游标更早的设备', async () => {
    const store = new MemorySyncStore()
    await applySync(
      store,
      request({
        deviceId: 'device-a',
        tags: [{ id: 'g1', name: '工作', color: '#C7A98C', kind: 'project', updatedAt: NOW - 1000, deletedAt: null, deviceId: 'device-a' }]
      }),
      NOW
    )
    const removed = await applySync(
      store,
      request({
        deviceId: 'device-a',
        cursor: 1,
        tags: [{ id: 'g1', name: '工作', color: '#C7A98C', kind: 'project', updatedAt: NOW, deletedAt: NOW, deviceId: 'device-a' }]
      }),
      NOW
    )
    expect(removed.tags[0]?.deletedAt).toBe(NOW)
  })
})

describe('同步 HTTP', () => {
  let server: Server | null = null

  afterEach(async () => {
    if (!server) return
    await new Promise<void>((resolve, reject) => {
      server?.close((error) => (error ? reject(error) : resolve()))
    })
    server = null
  })

  async function listen(): Promise<number> {
    const httpServer = createSyncHttpServer({
      token: 'test-token',
      store: new MemorySyncStore(),
      now: () => NOW
    })
    server = httpServer
    await new Promise<void>((resolve) => {
      httpServer.listen(0, '127.0.0.1', () => resolve())
    })
    return (httpServer.address() as AddressInfo).port
  }

  it('口令不对返回 401，正确口令能写入并拉回', async () => {
    const port = await listen()
    const url = `http://127.0.0.1:${port}/v1/sync`
    const denied = await fetch(url, {
      method: 'POST',
      headers: { authorization: 'Bearer wrong', 'content-type': 'application/json' },
      body: JSON.stringify(request({ deviceId: 'device-a' }))
    })
    expect(denied.status).toBe(401)

    const accepted = await fetch(url, {
      method: 'POST',
      headers: { authorization: 'Bearer test-token', 'content-type': 'application/json' },
      body: JSON.stringify(
        request({ deviceId: 'device-a', tasks: [task({ id: 't1', updatedAt: NOW - 10 })] })
      )
    })
    expect(accepted.status).toBe(200)
    const body = (await accepted.json()) as { cursor: number; tasks: Array<{ id: string }> }
    expect(body.cursor).toBe(1)
    expect(body.tasks.map((item) => item.id)).toEqual(['t1'])
  })

  it('已完成和未完成在同一张任务表里推上去再拉回来', async () => {
    expect(SCHEMA_SQL.match(/CREATE TABLE IF NOT EXISTS tasks/g)).toHaveLength(1)
    expect(SCHEMA_SQL).not.toMatch(/CREATE TABLE IF NOT EXISTS (done_tasks|completed_tasks|open_tasks)/)
    expect(SCHEMA_SQL).toContain("COMMENT '0 未完成，1 已完成'")

    const port = await listen()
    const url = `http://127.0.0.1:${port}/v1/sync`
    const headers = { authorization: 'Bearer test-token', 'content-type': 'application/json' }
    const pushed = await fetch(url, {
      method: 'POST',
      headers,
      body: JSON.stringify(
        request({
          deviceId: 'device-a',
          tasks: [
            task({ id: 'open', title: '未完成', status: 0, completedAt: null, updatedAt: NOW - 20 }),
            task({
              id: 'done',
              title: '已完成',
              status: 1,
              completedAt: NOW - 30,
              updatedAt: NOW - 10
            })
          ]
        })
      )
    })
    expect(pushed.status).toBe(200)

    const pulled = await fetch(url, {
      method: 'POST',
      headers,
      body: JSON.stringify(request({ deviceId: 'device-a', cursor: 0 }))
    })
    expect(pulled.status).toBe(200)
    const body = (await pulled.json()) as {
      tasks: Array<{ id: string; status: number; completedAt: number | null }>
    }
    const byId = new Map(body.tasks.map((item) => [item.id, item]))
    expect(byId.get('open')).toMatchObject({ status: 0, completedAt: null })
    expect(byId.get('done')).toMatchObject({ status: 1, completedAt: NOW - 30 })
  })

  it('写入后立刻把新游标推给正在监听的客户端', async () => {
    const port = await listen()
    const controller = new AbortController()
    const watch = await fetch(`http://127.0.0.1:${port}/v1/watch`, {
      headers: { authorization: 'Bearer test-token' },
      signal: controller.signal
    })
    expect(watch.status).toBe(200)
    const reader = watch.body?.getReader()
    expect(reader).toBeTruthy()
    const decoder = new TextDecoder()
    const line = new Promise<string>((resolve, reject) => {
      let buffer = ''
      const pump = (): void => {
        reader?.read().then(
          (chunk) => {
            if (chunk.done) {
              reject(new Error('监听提前结束'))
              return
            }
            buffer += decoder.decode(chunk.value, { stream: true })
            const newline = buffer.indexOf('\n')
            if (newline < 0) {
              pump()
              return
            }
            const text = buffer.slice(0, newline).trim()
            if (!text.startsWith('{')) {
              buffer = buffer.slice(newline + 1)
              pump()
              return
            }
            resolve(text)
          },
          (error: unknown) => reject(error)
        )
      }
      pump()
    })
    const pushed = await fetch(`http://127.0.0.1:${port}/v1/sync`, {
      method: 'POST',
      headers: { authorization: 'Bearer test-token', 'content-type': 'application/json' },
      body: JSON.stringify(request({ deviceId: 'device-b', tasks: [task({ id: 'live', updatedAt: NOW - 5 })] }))
    })
    expect(pushed.status).toBe(200)
    expect(JSON.parse(await line)).toEqual({ cursor: 1 })
    controller.abort()
  })
})
