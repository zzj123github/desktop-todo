import { existsSync, readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'

export interface SyncConfig {
  serverUrl: string
  token: string
}

const require = createRequire(import.meta.url)

function readEncryptedToken(dataDir: string): string | null {
  const file = path.join(dataDir, 'sync-token.bin')
  if (!existsSync(file)) return null
  try {
    const electron = require('electron') as {
      safeStorage?: {
        isEncryptionAvailable: () => boolean
        decryptString: (value: Buffer) => string
      }
    }
    if (!electron.safeStorage?.isEncryptionAvailable()) return null
    return electron.safeStorage.decryptString(readFileSync(file))
  } catch {
    return null
  }
}

/** 读用户数据目录里的 sync.json。没有文件就不同步。口令优先用 safeStorage 密文。 */
export function loadSyncConfig(dataDir: string): SyncConfig | null {
  if (!dataDir || dataDir === ':memory:') return null
  const file = path.join(dataDir, 'sync.json')
  if (!existsSync(file)) return null
  try {
    const parsed = JSON.parse(readFileSync(file, 'utf8')) as Record<string, unknown>
    const serverUrl = typeof parsed['serverUrl'] === 'string' ? parsed['serverUrl'].trim() : ''
    const fileToken = typeof parsed['token'] === 'string' ? parsed['token'] : ''
    const token = readEncryptedToken(dataDir) || fileToken
    if (!serverUrl || !token) return null
    return { serverUrl: serverUrl.replace(/\/+$/, ''), token }
  } catch {
    return null
  }
}

export function assertSyncUrl(serverUrl: string): void {
  const parsed = new URL(serverUrl)
  const local = parsed.hostname === 'localhost' || parsed.hostname === '127.0.0.1'
  if (parsed.protocol === 'https:') return
  if (parsed.protocol === 'http:' && local) return
  throw new Error('同步地址必须是 HTTPS')
}
