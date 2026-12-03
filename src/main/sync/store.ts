/**
 * 把本地 SQLite 行收成同步文档，并把服务器返回的获胜版本写回。
 * 界面查询不走这里。
 */
import type { SqliteDatabase } from '../db'
import {
  incomingWins,
  type LinkDoc,
  type SyncResponse,
  type TagDoc,
  type TaskDoc,
  type ViewDoc
} from '../../shared/syncEngine'

export type SentClock = Map<string, number>

interface TaskRow {
  id: string
  title: string
  note: string
  status: number
  priority: number
  due_at: number | null
  created_at: number
  updated_at: number
  completed_at: number | null
  sort_order: number
  deleted_at: number | null
  pending_sync: number
  sync_device: string
}

interface TagRow {
  id: string
  name: string
  color: string
  kind: string
  updated_at: number
  deleted_at: number | null
  pending_sync: number
  sync_device: string
}

interface ViewRow {
  id: string
  name: string
  filter_json: string
  sort_order: number
  created_at: number
  updated_at: number
  deleted_at: number | null
  pending_sync: number
  sync_device: string
}

interface DeletionRow {
  entity: string
  entity_id: string
  updated_at: number
}

const BATCH = 400

export function readCursor(database: SqliteDatabase): number {
  const row = database.prepare("SELECT value FROM meta WHERE key = 'sync_cursor'").get() as
    | { value: string }
    | undefined
  const cursor = row ? Number(row.value) : 0
  return Number.isInteger(cursor) && cursor > 0 ? cursor : 0
}

/** 还没把线上数据拉下来时，清掉待上传标记和游标，这次只拉不推。 */
export function prepareBaselinePull(database: SqliteDatabase): boolean {
  const row = database.prepare("SELECT value FROM meta WHERE key = 'sync_baseline_pulled'").get()
  if (row) return false
  database.prepare('UPDATE tasks SET pending_sync = 0').run()
  database.prepare('UPDATE tags SET pending_sync = 0').run()
  database.prepare('UPDATE views SET pending_sync = 0').run()
  database.prepare('DELETE FROM sync_deletions').run()
  database.prepare("INSERT OR REPLACE INTO meta (key, value) VALUES ('sync_cursor', '0')").run()
  return true
}

export function markBaselinePulled(database: SqliteDatabase): void {
  database
    .prepare("INSERT OR REPLACE INTO meta (key, value) VALUES ('sync_baseline_pulled', '1')")
    .run()
}

function linkKind(value: string, target: string): LinkDoc['kind'] {
  if (value === 'url' || value === 'folder' || value === 'file') return value
  return /^https?:\/\//i.test(target) ? 'url' : 'file'
}

function taskToDoc(database: SqliteDatabase, row: TaskRow, deviceId: string): TaskDoc {
  const links = database
    .prepare(
      'SELECT id, kind, target, display, sort_order FROM links WHERE task_id = ? AND deleted_at IS NULL ORDER BY sort_order ASC, rowid ASC'
    )
    .all(row.id) as Array<{
    id: string
    kind: string
    target: string
    display: string
    sort_order: number
  }>
  const relations = database
    .prepare(
      `SELECT tt.tag_id AS tag_id, g.kind AS kind
       FROM task_tags tt JOIN tags g ON g.id = tt.tag_id
       WHERE tt.task_id = ?`
    )
    .all(row.id) as Array<{ tag_id: string; kind: string }>
  let projectId: string | null = null
  const tagIds: string[] = []
  for (const relation of relations) {
    if (relation.kind === 'project') {
      if (!projectId) projectId = relation.tag_id
    } else {
      tagIds.push(relation.tag_id)
    }
  }
  const priority = row.priority === 1 || row.priority === 2 || row.priority === 3 ? row.priority : 0
  return {
    id: row.id,
    title: row.title,
    note: row.note,
    status: row.status === 1 ? 1 : 0,
    priority,
    dueAt: row.due_at,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
    completedAt: row.completed_at,
    sortOrder: row.sort_order,
    deletedAt: row.deleted_at,
    projectId,
    tagIds,
    links: links.map((link) => ({
      id: link.id,
      kind: linkKind(link.kind, link.target),
      target: link.target,
      display: link.display,
      sortOrder: link.sort_order
    })),
    deviceId: row.sync_device || deviceId
  }
}

function tagToDoc(row: TagRow, deviceId: string): TagDoc {
  return {
    id: row.id,
    name: row.name,
    color: row.color,
    kind: row.kind === 'project' ? 'project' : 'tag',
    updatedAt: row.updated_at,
    deletedAt: row.deleted_at,
    deviceId: row.sync_device || deviceId
  }
}

function viewToDoc(row: ViewRow, deviceId: string): ViewDoc {
  let filter: Record<string, unknown> = {}
  try {
    const parsed = JSON.parse(row.filter_json) as unknown
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
      filter = parsed as Record<string, unknown>
    }
  } catch {
    filter = {}
  }
  return {
    id: row.id,
    name: row.name,
    filter,
    sortOrder: row.sort_order,
    createdAt: row.created_at,
    updatedAt: row.updated_at || row.created_at,
    deletedAt: row.deleted_at,
    deviceId: row.sync_device || deviceId
  }
}

function tombstoneTask(row: DeletionRow, deviceId: string): TaskDoc {
  return {
    id: row.entity_id,
    title: '',
    note: '',
    status: 0,
    priority: 0,
    dueAt: null,
    createdAt: row.updated_at,
    updatedAt: row.updated_at,
    completedAt: null,
    sortOrder: 0,
    deletedAt: row.updated_at,
    projectId: null,
    tagIds: [],
    links: [],
    deviceId
  }
}

export function collectPending(
  database: SqliteDatabase,
  deviceId: string
): { deviceId: string; cursor: number; tasks: TaskDoc[]; tags: TagDoc[]; views: ViewDoc[] } {
  const tasks = (
    database.prepare('SELECT * FROM tasks WHERE pending_sync = 1 LIMIT ?').all(BATCH) as TaskRow[]
  ).map((row) => taskToDoc(database, row, deviceId))
  const tags = (
    database.prepare('SELECT * FROM tags WHERE pending_sync = 1 LIMIT ?').all(BATCH) as TagRow[]
  ).map((row) => tagToDoc(row, deviceId))
  const views = (
    database.prepare('SELECT * FROM views WHERE pending_sync = 1 LIMIT ?').all(BATCH) as ViewRow[]
  ).map((row) => viewToDoc(row, deviceId))
  const known = new Set([
    ...tasks.map((item) => `task:${item.id}`),
    ...tags.map((item) => `tag:${item.id}`),
    ...views.map((item) => `view:${item.id}`)
  ])
  const deletions = database
    .prepare('SELECT entity, entity_id, updated_at FROM sync_deletions LIMIT ?')
    .all(BATCH) as DeletionRow[]
  for (const row of deletions) {
    const key = `${row.entity}:${row.entity_id}`
    if (known.has(key)) continue
    if (row.entity === 'task') tasks.push(tombstoneTask(row, deviceId))
    else if (row.entity === 'tag') {
      tags.push({
        id: row.entity_id,
        name: '',
        color: '#C7A98C',
        kind: 'tag',
        updatedAt: row.updated_at,
        deletedAt: row.updated_at,
        deviceId
      })
    } else if (row.entity === 'view') {
      views.push({
        id: row.entity_id,
        name: '',
        filter: {},
        sortOrder: 0,
        createdAt: row.updated_at,
        updatedAt: row.updated_at,
        deletedAt: row.updated_at,
        deviceId
      })
    }
  }
  return { deviceId, cursor: readCursor(database), tasks, tags, views }
}

function localClock(
  database: SqliteDatabase,
  table: 'tasks' | 'tags' | 'views',
  id: string
): { updatedAt: number; pending: boolean; deviceId: string } | null {
  const row = database
    .prepare(`SELECT updated_at, pending_sync, sync_device FROM ${table} WHERE id = ?`)
    .get(id) as
    | { updated_at: number; pending_sync: number; sync_device: string }
    | undefined
  if (!row) return null
  return { updatedAt: row.updated_at, pending: row.pending_sync === 1, deviceId: row.sync_device }
}

function shouldApply(
  local: { updatedAt: number; pending: boolean; deviceId: string } | null,
  remoteUpdatedAt: number,
  remoteDeviceId: string,
  localDeviceId: string,
  sentAt: number | undefined
): boolean {
  if (!local) return true
  if (sentAt !== undefined && local.updatedAt === sentAt) return true
  const existingDevice = local.pending ? local.deviceId || localDeviceId : local.deviceId
  return incomingWins(remoteUpdatedAt, remoteDeviceId, local.updatedAt, existingDevice || null)
}

function forgetDeletion(database: SqliteDatabase, entity: string, id: string): void {
  database.prepare('DELETE FROM sync_deletions WHERE entity = ? AND entity_id = ?').run(entity, id)
}

function writeTag(database: SqliteDatabase, doc: TagDoc): void {
  database
    .prepare(
      `INSERT INTO tags (id, name, color, kind, updated_at, deleted_at, pending_sync, sync_device)
       VALUES (@id, @name, @color, @kind, @updatedAt, @deletedAt, 0, @deviceId)
       ON CONFLICT(id) DO UPDATE SET
         name = excluded.name, color = excluded.color, kind = excluded.kind,
         updated_at = excluded.updated_at, deleted_at = excluded.deleted_at,
         pending_sync = 0, sync_device = excluded.sync_device`
    )
    .run({
      id: doc.id,
      name: doc.name,
      color: doc.color,
      kind: doc.kind,
      updatedAt: doc.updatedAt,
      deletedAt: doc.deletedAt,
      deviceId: doc.deviceId
    })
}

function writeView(database: SqliteDatabase, doc: ViewDoc): void {
  database
    .prepare(
      `INSERT INTO views (
         id, name, filter_json, sort_order, created_at, updated_at, deleted_at, pending_sync, sync_device
       ) VALUES (@id, @name, @filter, @sortOrder, @createdAt, @updatedAt, @deletedAt, 0, @deviceId)
       ON CONFLICT(id) DO UPDATE SET
         name = excluded.name, filter_json = excluded.filter_json, sort_order = excluded.sort_order,
         created_at = excluded.created_at, updated_at = excluded.updated_at, deleted_at = excluded.deleted_at,
         pending_sync = 0, sync_device = excluded.sync_device`
    )
    .run({
      id: doc.id,
      name: doc.name,
      filter: JSON.stringify(doc.filter),
      sortOrder: doc.sortOrder,
      createdAt: doc.createdAt,
      updatedAt: doc.updatedAt,
      deletedAt: doc.deletedAt,
      deviceId: doc.deviceId
    })
}

function writeTask(database: SqliteDatabase, doc: TaskDoc): void {
  const previous = database
    .prepare('SELECT id, last_checked_at FROM links WHERE task_id = ?')
    .all(doc.id) as Array<{ id: string; last_checked_at: number | null }>
  const checked = new Map(previous.map((row) => [row.id, row.last_checked_at]))
  database
    .prepare(
      `INSERT INTO tasks (
         id, title, note, status, priority, due_at, created_at, updated_at, completed_at, sort_order,
         deleted_at, pending_sync, sync_device
       ) VALUES (
         @id, @title, @note, @status, @priority, @dueAt, @createdAt, @updatedAt, @completedAt, @sortOrder,
         @deletedAt, 0, @deviceId
       )
       ON CONFLICT(id) DO UPDATE SET
         title = excluded.title, note = excluded.note, status = excluded.status,
         priority = excluded.priority, due_at = excluded.due_at, created_at = excluded.created_at,
         updated_at = excluded.updated_at, completed_at = excluded.completed_at,
         sort_order = excluded.sort_order, deleted_at = excluded.deleted_at,
         pending_sync = 0, sync_device = excluded.sync_device`
    )
    .run({
      id: doc.id,
      title: doc.title || (doc.deletedAt ? '已删除' : '未命名'),
      note: doc.note,
      status: doc.status,
      priority: doc.priority,
      dueAt: doc.dueAt,
      createdAt: doc.createdAt,
      updatedAt: doc.updatedAt,
      completedAt: doc.completedAt,
      sortOrder: doc.sortOrder,
      deletedAt: doc.deletedAt,
      deviceId: doc.deviceId
    })
  database.prepare('DELETE FROM links WHERE task_id = ?').run(doc.id)
  database.prepare('DELETE FROM task_tags WHERE task_id = ?').run(doc.id)
  if (doc.deletedAt) return
  const insertLink = database.prepare(
    `INSERT INTO links (id, task_id, kind, target, display, sort_order, last_checked_at, deleted_at)
     VALUES (?, ?, ?, ?, ?, ?, ?, NULL)`
  )
  for (const link of doc.links) {
    insertLink.run(
      link.id,
      doc.id,
      link.kind,
      link.target,
      link.display,
      link.sortOrder,
      checked.get(link.id) ?? null
    )
  }
  const insertRelation = database.prepare(
    'INSERT OR IGNORE INTO task_tags (task_id, tag_id) VALUES (?, ?)'
  )
  // task_tags.tag_id 对 tags(id) 有外键。远端任务可能引用本地还没有的项目/标签
  // （例如另一台设备在基线拉取前建的分类，从没上传过），直接插入会触发外键失败并
  // 回滚整个同步事务。跳过这类悬空引用，任务本体照常写入，等分类同步下来后再补关系。
  const tagExists = database.prepare('SELECT 1 FROM tags WHERE id = ?')
  const relate = (tagId: string): void => {
    if (tagExists.get(tagId)) insertRelation.run(doc.id, tagId)
  }
  if (doc.projectId) relate(doc.projectId)
  for (const tagId of doc.tagIds) {
    if (tagId !== doc.projectId) relate(tagId)
  }
}

export function applyRemote(
  database: SqliteDatabase,
  response: SyncResponse,
  localDeviceId: string,
  sent: SentClock,
  force = false
): void {
  for (const tag of response.tags) {
    const local = localClock(database, 'tags', tag.id)
    if (
      force ||
      shouldApply(local, tag.updatedAt, tag.deviceId, localDeviceId, sent.get(`tag:${tag.id}`))
    ) {
      writeTag(database, tag)
    }
    forgetDeletion(database, 'tag', tag.id)
  }
  for (const task of response.tasks) {
    const local = localClock(database, 'tasks', task.id)
    if (
      force ||
      shouldApply(local, task.updatedAt, task.deviceId, localDeviceId, sent.get(`task:${task.id}`))
    ) {
      writeTask(database, task)
    }
    forgetDeletion(database, 'task', task.id)
  }
  for (const view of response.views) {
    const local = localClock(database, 'views', view.id)
    if (
      force ||
      shouldApply(local, view.updatedAt, view.deviceId, localDeviceId, sent.get(`view:${view.id}`))
    ) {
      writeView(database, view)
    }
    forgetDeletion(database, 'view', view.id)
  }
  database
    .prepare("INSERT OR REPLACE INTO meta (key, value) VALUES ('sync_cursor', ?)")
    .run(String(response.cursor))
}
