import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http'
import { timingSafeEqual } from 'node:crypto'
import { applySync, SyncProtocolError, type SyncStore } from '../../src/shared/syncEngine'

const MAX_BODY = 2_000_000
const watchers = new Set<ServerResponse>()

function publish(cursor: number): void {
  const line = `${JSON.stringify({ cursor })}\n`
  for (const client of watchers) {
    try {
      client.write(line)
    } catch {
      watchers.delete(client)
    }
  }
}

export interface SyncHttpOptions {
  token: string
  store: SyncStore
  now?: () => number
}

function tokenMatches(header: string | undefined, token: string): boolean {
  if (!token || !header) return false
  const expected = Buffer.from(`Bearer ${token}`)
  const actual = Buffer.from(header)
  if (expected.length !== actual.length) return false
  return timingSafeEqual(expected, actual)
}

function readBody(req: IncomingMessage): Promise<string> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = []
    let size = 0
    req.on('data', (chunk: Buffer) => {
      size += chunk.length
      if (size > MAX_BODY) {
        reject(new SyncProtocolError('请求体过大'))
        req.destroy()
        return
      }
      chunks.push(chunk)
    })
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')))
    req.on('error', reject)
  })
}

function sendJson(res: ServerResponse, status: number, body: unknown): void {
  const payload = JSON.stringify(body)
  res.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'content-length': Buffer.byteLength(payload)
  })
  res.end(payload)
}

export function createSyncHttpServer(options: SyncHttpOptions): Server {
  const now = options.now ?? (() => Date.now())
  return createServer((req, res) => {
    void handle(req, res, options, now).catch((error: unknown) => {
      if (res.headersSent) return
      const message = error instanceof Error ? error.message : '同步失败'
      sendJson(res, 500, { error: message })
    })
  })
}

async function handle(
  req: IncomingMessage,
  res: ServerResponse,
  options: SyncHttpOptions,
  now: () => number
): Promise<void> {
  const url = new URL(req.url || '/', 'http://127.0.0.1')
  if (req.method === 'GET' && url.pathname === '/health') {
    sendJson(res, 200, { ok: true })
    return
  }
  if (req.method === 'GET' && url.pathname === '/v1/watch') {
    if (!tokenMatches(req.headers.authorization, options.token)) {
      sendJson(res, 401, { error: '未授权' })
      return
    }
    res.writeHead(200, {
      'content-type': 'application/x-ndjson; charset=utf-8',
      'cache-control': 'no-cache',
      connection: 'keep-alive'
    })
    res.write('\n')
    watchers.add(res)
    const drop = (): void => {
      watchers.delete(res)
    }
    req.on('close', drop)
    res.on('close', drop)
    return
  }
  if (req.method !== 'POST' || url.pathname !== '/v1/sync') {
    sendJson(res, 404, { error: '不存在' })
    return
  }
  if (!tokenMatches(req.headers.authorization, options.token)) {
    sendJson(res, 401, { error: '未授权' })
    return
  }
  try {
    const text = await readBody(req)
    const body: unknown = text ? JSON.parse(text) : {}
    const response = await applySync(options.store, body, now(), publish)
    sendJson(res, 200, response)
  } catch (error) {
    if (error instanceof SyncProtocolError || error instanceof SyntaxError) {
      sendJson(res, 400, { error: error.message })
      return
    }
    throw error
  }
}
