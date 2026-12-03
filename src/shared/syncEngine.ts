/**
 * 同步协议与后写获胜（last-write-wins）纯逻辑。
 * 桌面端、sync-server 共用。不读数据库口令，不连 MySQL。
 */

export const SYNC_BATCH_LIMIT = 400
export const CLOCK_SKEW_MS = 5 * 60 * 1000

export class SyncProtocolError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'SyncProtocolError'
  }
}

export interface LinkDoc {
  id: string
  kind: 'url' | 'folder' | 'file'
  target: string
  display: string
  sortOrder: number
}

export interface TaskDoc {
  id: string
  title: string
  note: string
  status: 0 | 1
  priority: 0 | 1 | 2 | 3
  dueAt: number | null
  createdAt: number
  updatedAt: number
  completedAt: number | null
  sortOrder: number
  deletedAt: number | null
  projectId: string | null
  tagIds: string[]
  links: LinkDoc[]
  deviceId: string
}

export interface TagDoc {
  id: string
  name: string
  color: string
  kind: 'project' | 'tag'
  updatedAt: number
  deletedAt: number | null
  deviceId: string
}

export interface ViewDoc {
  id: string
  name: string
  filter: Record<string, unknown>
  sortOrder: number
  createdAt: number
  updatedAt: number
  deletedAt: number | null
  deviceId: string
}

export interface SyncRequest {
  deviceId: string
  cursor: number
  tasks?: TaskDoc[]
  tags?: TagDoc[]
  views?: ViewDoc[]
}

export interface SyncResponse {
  cursor: number
  tasks: TaskDoc[]
  tags: TagDoc[]
  views: ViewDoc[]
}

export interface EntityClock {
  updatedAt: number
  deviceId: string
}

export interface SyncTx {
  getClock(entity: 'task' | 'tag' | 'view', id: string): Promise<EntityClock | null>
  writeTask(doc: TaskDoc, rev: number): Promise<void>
  writeTag(doc: TagDoc, rev: number): Promise<void>
  writeView(doc: ViewDoc, rev: number): Promise<void>
  nextRev(): Promise<number>
  maxRev(): Promise<number>
  since(cursor: number): Promise<{ tasks: TaskDoc[]; tags: TagDoc[]; views: ViewDoc[] }>
  getTask(id: string): Promise<TaskDoc | null>
  getTag(id: string): Promise<TagDoc | null>
  getView(id: string): Promise<ViewDoc | null>
}

export interface SyncStore {
  transaction<T>(run: (tx: SyncTx) => Promise<T>): Promise<T>
}

export function clampUpdatedAt(updatedAt: number, now: number): number {
  if (!Number.isFinite(updatedAt)) return now
  if (updatedAt > now + CLOCK_SKEW_MS) return now
  return Math.trunc(updatedAt)
}

/**
 * 时间新的赢。同一毫秒用 deviceId 的字典序，较大者赢，结果与到达顺序无关。
 * 同一设备重复推送同一时间视为幂等成功。
 */
export function incomingWins(
  incomingUpdatedAt: number,
  incomingDeviceId: string,
  existingUpdatedAt: number | null,
  existingDeviceId: string | null
): boolean {
  if (existingUpdatedAt === null) return true
  if (incomingUpdatedAt > existingUpdatedAt) return true
  if (incomingUpdatedAt < existingUpdatedAt) return false
  if (!existingDeviceId || incomingDeviceId === existingDeviceId) return true
  return incomingDeviceId > existingDeviceId
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
}

function requireId(value: unknown, label: string): string {
  if (typeof value !== 'string' || value.trim() === '' || value.length > 64) {
    throw new SyncProtocolError(`${label}不合法`)
  }
  return value
}

function requireDeviceId(value: unknown): string {
  if (typeof value !== 'string' || value.trim() === '' || value.length > 64) {
    throw new SyncProtocolError('deviceId 不合法')
  }
  return value
}

function requireCursor(value: unknown): number {
  if (typeof value !== 'number' || !Number.isInteger(value) || value < 0) {
    throw new SyncProtocolError('cursor 不合法')
  }
  return value
}

function optionalTime(value: unknown, now: number): number | null {
  if (value === null || value === undefined) return null
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    throw new SyncProtocolError('时间不合法')
  }
  return clampUpdatedAt(value, now)
}

function requireText(value: unknown, label: string, max: number, allowEmpty: boolean): string {
  if (typeof value !== 'string' || value.length > max || (!allowEmpty && value.trim() === '')) {
    throw new SyncProtocolError(`${label}不合法`)
  }
  return value
}

export function normalizeTask(raw: unknown, deviceId: string, now: number): TaskDoc {
  if (!isRecord(raw)) throw new SyncProtocolError('任务不合法')
  const deletedAt = optionalTime(raw['deletedAt'], now)
  const updatedAt = clampUpdatedAt(
    typeof raw['updatedAt'] === 'number' ? raw['updatedAt'] : Number.NaN,
    now
  )
  const status = raw['status'] === 1 ? 1 : raw['status'] === 0 ? 0 : null
  if (status === null) throw new SyncProtocolError('任务状态不合法')
  const priority = raw['priority']
  if (priority !== 0 && priority !== 1 && priority !== 2 && priority !== 3) {
    throw new SyncProtocolError('优先级不合法')
  }
  const linksRaw = raw['links']
  if (!Array.isArray(linksRaw)) throw new SyncProtocolError('链接不合法')
  const links = linksRaw.map((item) => normalizeLink(item))
  const tagIdsRaw = raw['tagIds']
  if (!Array.isArray(tagIdsRaw)) throw new SyncProtocolError('标签不合法')
  const tagIds = Array.from(
    new Set(tagIdsRaw.map((item) => requireId(item, '标签')))
  )
  const projectId =
    raw['projectId'] === null || raw['projectId'] === undefined
      ? null
      : requireId(raw['projectId'], '项目')
  const createdAt =
    typeof raw['createdAt'] === 'number' && Number.isFinite(raw['createdAt'])
      ? Math.trunc(raw['createdAt'])
      : updatedAt
  return {
    id: requireId(raw['id'], '任务'),
    title: requireText(raw['title'], '标题', 2000, deletedAt !== null),
    note: requireText(raw['note'] ?? '', '备注', 100000, true),
    status,
    priority,
    dueAt: optionalTime(raw['dueAt'], now),
    createdAt,
    updatedAt,
    completedAt: optionalTime(raw['completedAt'], now),
    sortOrder:
      typeof raw['sortOrder'] === 'number' && Number.isFinite(raw['sortOrder'])
        ? raw['sortOrder']
        : 0,
    deletedAt: deletedAt !== null && deletedAt > updatedAt ? updatedAt : deletedAt,
    projectId,
    tagIds: tagIds.filter((id) => id !== projectId),
    links,
    deviceId
  }
}

function normalizeLink(raw: unknown): LinkDoc {
  if (!isRecord(raw)) throw new SyncProtocolError('链接不合法')
  const kind = raw['kind']
  if (kind !== 'url' && kind !== 'folder' && kind !== 'file') {
    throw new SyncProtocolError('链接类型不合法')
  }
  return {
    id: requireId(raw['id'], '链接'),
    kind,
    target: requireText(raw['target'], '链接地址', 4000, false),
    display: requireText(raw['display'] ?? '', '链接标题', 500, true),
    sortOrder:
      typeof raw['sortOrder'] === 'number' && Number.isFinite(raw['sortOrder'])
        ? Math.trunc(raw['sortOrder'])
        : 0
  }
}

export function normalizeTag(raw: unknown, deviceId: string, now: number): TagDoc {
  if (!isRecord(raw)) throw new SyncProtocolError('标签不合法')
  const kind = raw['kind'] === 'project' ? 'project' : raw['kind'] === 'tag' ? 'tag' : null
  if (!kind) throw new SyncProtocolError('标签类型不合法')
  const deletedAt = optionalTime(raw['deletedAt'], now)
  const updatedAt = clampUpdatedAt(
    typeof raw['updatedAt'] === 'number' ? raw['updatedAt'] : Number.NaN,
    now
  )
  const color = typeof raw['color'] === 'string' ? raw['color'] : '#C7A98C'
  return {
    id: requireId(raw['id'], '标签'),
    name: requireText(raw['name'], '名称', 255, deletedAt !== null),
    color: /^#[0-9a-fA-F]{6}$/.test(color) ? color : '#C7A98C',
    kind,
    updatedAt,
    deletedAt: deletedAt !== null && deletedAt > updatedAt ? updatedAt : deletedAt,
    deviceId
  }
}

export function normalizeView(raw: unknown, deviceId: string, now: number): ViewDoc {
  if (!isRecord(raw)) throw new SyncProtocolError('视图不合法')
  const deletedAt = optionalTime(raw['deletedAt'], now)
  const updatedAt = clampUpdatedAt(
    typeof raw['updatedAt'] === 'number' ? raw['updatedAt'] : Number.NaN,
    now
  )
  const filter = raw['filter']
  if (!isRecord(filter) && filter !== undefined) throw new SyncProtocolError('视图筛选不合法')
  const createdAt =
    typeof raw['createdAt'] === 'number' && Number.isFinite(raw['createdAt'])
      ? Math.trunc(raw['createdAt'])
      : updatedAt
  return {
    id: requireId(raw['id'], '视图'),
    name: requireText(raw['name'], '视图名称', 255, deletedAt !== null),
    filter: isRecord(filter) ? filter : {},
    sortOrder:
      typeof raw['sortOrder'] === 'number' && Number.isFinite(raw['sortOrder'])
        ? Math.trunc(raw['sortOrder'])
        : 0,
    createdAt,
    updatedAt,
    deletedAt: deletedAt !== null && deletedAt > updatedAt ? updatedAt : deletedAt,
    deviceId
  }
}

function listOrEmpty(value: unknown, label: string): unknown[] {
  if (value === undefined) return []
  if (!Array.isArray(value)) throw new SyncProtocolError(`${label}不合法`)
  return value
}

function mergeById<T extends { id: string }>(primary: T[], extra: Array<T | null>): T[] {
  const map = new Map(primary.map((item) => [item.id, item]))
  for (const item of extra) {
    if (item) map.set(item.id, item)
  }
  return [...map.values()]
}

export async function applySync(
  store: SyncStore,
  request: unknown,
  now: number,
  onWrite?: (cursor: number) => void
): Promise<SyncResponse> {
  if (!isRecord(request)) throw new SyncProtocolError('请求不合法')
  const deviceId = requireDeviceId(request['deviceId'])
  const cursor = requireCursor(request['cursor'] ?? 0)
  const tags = listOrEmpty(request['tags'], '标签').map((item) => normalizeTag(item, deviceId, now))
  const tasks = listOrEmpty(request['tasks'], '任务').map((item) => normalizeTask(item, deviceId, now))
  const views = listOrEmpty(request['views'], '视图').map((item) => normalizeView(item, deviceId, now))
  if (
    tags.length > SYNC_BATCH_LIMIT ||
    tasks.length > SYNC_BATCH_LIMIT ||
    views.length > SYNC_BATCH_LIMIT
  ) {
    throw new SyncProtocolError(`单次最多同步 ${SYNC_BATCH_LIMIT} 条`)
  }

  const result = await store.transaction(async (tx) => {
    let wrote = false
    const rejectedTags: string[] = []
    const rejectedTasks: string[] = []
    const rejectedViews: string[] = []

    for (const tag of tags) {
      const clock = await tx.getClock('tag', tag.id)
      if (
        !incomingWins(tag.updatedAt, tag.deviceId, clock?.updatedAt ?? null, clock?.deviceId ?? null)
      ) {
        rejectedTags.push(tag.id)
        continue
      }
      await tx.writeTag(tag, await tx.nextRev())
      wrote = true
    }
    for (const task of tasks) {
      const clock = await tx.getClock('task', task.id)
      if (
        !incomingWins(
          task.updatedAt,
          task.deviceId,
          clock?.updatedAt ?? null,
          clock?.deviceId ?? null
        )
      ) {
        rejectedTasks.push(task.id)
        continue
      }
      await tx.writeTask(task, await tx.nextRev())
      wrote = true
    }
    for (const view of views) {
      const clock = await tx.getClock('view', view.id)
      if (
        !incomingWins(
          view.updatedAt,
          view.deviceId,
          clock?.updatedAt ?? null,
          clock?.deviceId ?? null
        )
      ) {
        rejectedViews.push(view.id)
        continue
      }
      await tx.writeView(view, await tx.nextRev())
      wrote = true
    }

    const delta = await tx.since(cursor)
    const [tagExtras, taskExtras, viewExtras] = await Promise.all([
      Promise.all(rejectedTags.map((id) => tx.getTag(id))),
      Promise.all(rejectedTasks.map((id) => tx.getTask(id))),
      Promise.all(rejectedViews.map((id) => tx.getView(id)))
    ])
    return {
      wrote,
      response: {
        cursor: await tx.maxRev(),
        tasks: mergeById(delta.tasks, taskExtras),
        tags: mergeById(delta.tags, tagExtras),
        views: mergeById(delta.views, viewExtras)
      }
    }
  })
  if (result.wrote) onWrite?.(result.response.cursor)
  return result.response
}

interface Stored<T> {
  doc: T
  rev: number
}

function copy<T>(value: T): T {
  return structuredClone(value)
}

export class MemorySyncStore implements SyncStore {
  private rev = 0
  private tasks = new Map<string, Stored<TaskDoc>>()
  private tags = new Map<string, Stored<TagDoc>>()
  private views = new Map<string, Stored<ViewDoc>>()

  async transaction<T>(run: (tx: SyncTx) => Promise<T>): Promise<T> {
    const snapshot = {
      rev: this.rev,
      tasks: new Map(Array.from(this.tasks, ([id, row]) => [id, copy(row)])),
      tags: new Map(Array.from(this.tags, ([id, row]) => [id, copy(row)])),
      views: new Map(Array.from(this.views, ([id, row]) => [id, copy(row)]))
    }
    try {
      return await run(this.asTx())
    } catch (error) {
      this.rev = snapshot.rev
      this.tasks = snapshot.tasks
      this.tags = snapshot.tags
      this.views = snapshot.views
      throw error
    }
  }

  private asTx(): SyncTx {
    const clockOf = <T extends { updatedAt: number; deviceId: string }>(
      map: Map<string, Stored<T>>,
      id: string
    ): EntityClock | null => {
      const row = map.get(id)
      if (!row) return null
      return { updatedAt: row.doc.updatedAt, deviceId: row.doc.deviceId }
    }
    return {
      getClock: async (entity, id) => {
        if (entity === 'task') return clockOf(this.tasks, id)
        if (entity === 'tag') return clockOf(this.tags, id)
        return clockOf(this.views, id)
      },
      writeTask: async (doc, rev) => {
        this.tasks.set(doc.id, { doc: copy(doc), rev })
      },
      writeTag: async (doc, rev) => {
        this.tags.set(doc.id, { doc: copy(doc), rev })
      },
      writeView: async (doc, rev) => {
        this.views.set(doc.id, { doc: copy(doc), rev })
      },
      nextRev: async () => {
        this.rev += 1
        return this.rev
      },
      maxRev: async () => this.rev,
      since: async (cursor) => ({
        tasks: Array.from(this.tasks.values())
          .filter((row) => row.rev > cursor)
          .map((row) => copy(row.doc)),
        tags: Array.from(this.tags.values())
          .filter((row) => row.rev > cursor)
          .map((row) => copy(row.doc)),
        views: Array.from(this.views.values())
          .filter((row) => row.rev > cursor)
          .map((row) => copy(row.doc))
      }),
      getTask: async (id) => copy(this.tasks.get(id)?.doc ?? null),
      getTag: async (id) => copy(this.tags.get(id)?.doc ?? null),
      getView: async (id) => copy(this.views.get(id)?.doc ?? null)
    }
  }
}
