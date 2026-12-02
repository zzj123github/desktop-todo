import type { Pool, PoolConnection, RowDataPacket } from 'mysql2/promise'
import type {
  LinkDoc,
  SyncStore,
  SyncTx,
  TagDoc,
  TaskDoc,
  ViewDoc
} from '../../src/shared/syncEngine'
import { ENSURE_COUNTER_SQL, SCHEMA_SQL } from './schema'

interface TaskRow extends RowDataPacket {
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
  device_id: string
  project_id: string | null
}

interface TagRow extends RowDataPacket {
  id: string
  name: string
  color: string
  kind: string
  updated_at: number
  deleted_at: number | null
  device_id: string
}

interface ViewRow extends RowDataPacket {
  id: string
  name: string
  filter_json: string | Record<string, unknown>
  sort_order: number
  created_at: number
  updated_at: number
  deleted_at: number | null
  device_id: string
}

interface LinkRow extends RowDataPacket {
  id: string
  kind: string
  target: string
  display_name: string
  sort_order: number
}

interface IdRow extends RowDataPacket {
  tag_id: string
}

export async function migrateMysql(pool: Pool): Promise<void> {
  const statements = SCHEMA_SQL.split(';').map((statement) => statement.trim()).filter(Boolean)
  for (const statement of statements) {
    await pool.query(statement)
  }
  await pool.query(ENSURE_COUNTER_SQL)
}

function asKind(value: string): 'url' | 'folder' | 'file' {
  return value === 'folder' || value === 'file' ? value : 'url'
}

function asTagKind(value: string): 'project' | 'tag' {
  return value === 'project' ? 'project' : 'tag'
}

function parseFilter(value: string | Record<string, unknown>): Record<string, unknown> {
  if (value && typeof value === 'object') return value
  try {
    const parsed = JSON.parse(value) as unknown
    return parsed !== null && typeof parsed === 'object' && !Array.isArray(parsed)
      ? (parsed as Record<string, unknown>)
      : {}
  } catch {
    return {}
  }
}

export class MysqlSyncStore implements SyncStore {
  constructor(private readonly pool: Pool) {}

  async transaction<T>(run: (tx: SyncTx) => Promise<T>): Promise<T> {
    const connection = await this.pool.getConnection()
    try {
      await connection.beginTransaction()
      const result = await run(mysqlTx(connection))
      await connection.commit()
      return result
    } catch (error) {
      await connection.rollback()
      throw error
    } finally {
      connection.release()
    }
  }
}

function mysqlTx(connection: PoolConnection): SyncTx {
  async function taskDoc(id: string): Promise<TaskDoc | null> {
    const [rows] = await connection.query<TaskRow[]>('SELECT * FROM tasks WHERE id = ?', [id])
    const row = rows[0]
    if (!row) return null
    const [linkRows] = await connection.query<LinkRow[]>(
      'SELECT id, kind, target, display_name, sort_order FROM links WHERE task_id = ? AND deleted_at IS NULL ORDER BY sort_order ASC, id ASC',
      [id]
    )
    const [tagRows] = await connection.query<IdRow[]>(
      'SELECT tag_id FROM task_tags WHERE task_id = ? AND deleted_at IS NULL ORDER BY tag_id ASC',
      [id]
    )
    const tagIds = tagRows.map((item) => item.tag_id).filter((tagId) => tagId !== row.project_id)
    return {
      id: row.id,
      title: row.title,
      note: row.note,
      status: row.status === 1 ? 1 : 0,
      priority: (row.priority === 1 || row.priority === 2 || row.priority === 3 ? row.priority : 0) as 0 | 1 | 2 | 3,
      dueAt: row.due_at,
      createdAt: Number(row.created_at),
      updatedAt: Number(row.updated_at),
      completedAt: row.completed_at === null ? null : Number(row.completed_at),
      sortOrder: Number(row.sort_order),
      deletedAt: row.deleted_at === null ? null : Number(row.deleted_at),
      projectId: row.project_id,
      tagIds,
      links: linkRows.map((link) => ({
        id: link.id,
        kind: asKind(link.kind),
        target: link.target,
        display: link.display_name,
        sortOrder: Number(link.sort_order)
      })),
      deviceId: row.device_id
    }
  }

  async function tagDoc(id: string): Promise<TagDoc | null> {
    const [rows] = await connection.query<TagRow[]>('SELECT * FROM tags WHERE id = ?', [id])
    const row = rows[0]
    if (!row) return null
    return {
      id: row.id,
      name: row.name,
      color: row.color,
      kind: asTagKind(row.kind),
      updatedAt: Number(row.updated_at),
      deletedAt: row.deleted_at === null ? null : Number(row.deleted_at),
      deviceId: row.device_id
    }
  }

  async function viewDoc(id: string): Promise<ViewDoc | null> {
    const [rows] = await connection.query<ViewRow[]>('SELECT * FROM views WHERE id = ?', [id])
    const row = rows[0]
    if (!row) return null
    return {
      id: row.id,
      name: row.name,
      filter: parseFilter(row.filter_json),
      sortOrder: Number(row.sort_order),
      createdAt: Number(row.created_at),
      updatedAt: Number(row.updated_at),
      deletedAt: row.deleted_at === null ? null : Number(row.deleted_at),
      deviceId: row.device_id
    }
  }

  return {
    getClock: async (entity, id) => {
      const table = entity === 'task' ? 'tasks' : entity === 'tag' ? 'tags' : 'views'
      const [rows] = await connection.query<Array<RowDataPacket & { updated_at: number; device_id: string }>>(
        `SELECT updated_at, device_id FROM ${table} WHERE id = ?`,
        [id]
      )
      const row = rows[0]
      if (!row) return null
      return { updatedAt: Number(row.updated_at), deviceId: row.device_id }
    },
    writeTask: async (doc, rev) => {
      await connection.query(
        `INSERT INTO tasks (
           id, title, note, status, priority, due_at, created_at, updated_at, completed_at,
           sort_order, deleted_at, device_id, rev, project_id
         ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON DUPLICATE KEY UPDATE
           title = VALUES(title), note = VALUES(note), status = VALUES(status),
           priority = VALUES(priority), due_at = VALUES(due_at), created_at = VALUES(created_at),
           updated_at = VALUES(updated_at), completed_at = VALUES(completed_at),
           sort_order = VALUES(sort_order), deleted_at = VALUES(deleted_at),
           device_id = VALUES(device_id), rev = VALUES(rev), project_id = VALUES(project_id)`,
        [
          doc.id, doc.title, doc.note, doc.status, doc.priority, doc.dueAt, doc.createdAt,
          doc.updatedAt, doc.completedAt, doc.sortOrder, doc.deletedAt, doc.deviceId, rev, doc.projectId
        ]
      )
      await connection.query(
        'UPDATE links SET deleted_at = ?, updated_at = ?, rev = ? WHERE task_id = ? AND deleted_at IS NULL',
        [doc.updatedAt, doc.updatedAt, rev, doc.id]
      )
      await connection.query(
        'UPDATE task_tags SET deleted_at = ?, updated_at = ?, rev = ? WHERE task_id = ? AND deleted_at IS NULL',
        [doc.updatedAt, doc.updatedAt, rev, doc.id]
      )
      for (const link of doc.links) {
        await connection.query(
          `INSERT INTO links (id, task_id, kind, target, display_name, sort_order, updated_at, deleted_at, rev)
           VALUES (?, ?, ?, ?, ?, ?, ?, NULL, ?)
           ON DUPLICATE KEY UPDATE
             task_id = VALUES(task_id), kind = VALUES(kind), target = VALUES(target),
             display_name = VALUES(display_name), sort_order = VALUES(sort_order),
             updated_at = VALUES(updated_at), deleted_at = NULL, rev = VALUES(rev)`,
          [link.id, doc.id, link.kind, link.target, link.display, link.sortOrder, doc.updatedAt, rev]
        )
      }
      const membership = [
        ...(doc.projectId ? [doc.projectId] : []),
        ...doc.tagIds.filter((id) => id !== doc.projectId)
      ]
      for (const tagId of membership) {
        await connection.query(
          `INSERT INTO task_tags (task_id, tag_id, updated_at, deleted_at, rev)
           VALUES (?, ?, ?, NULL, ?)
           ON DUPLICATE KEY UPDATE updated_at = VALUES(updated_at), deleted_at = NULL, rev = VALUES(rev)`,
          [doc.id, tagId, doc.updatedAt, rev]
        )
      }
    },
    writeTag: async (doc, rev) => {
      await connection.query(
        `INSERT INTO tags (id, name, color, kind, updated_at, deleted_at, device_id, rev)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)
         ON DUPLICATE KEY UPDATE
           name = VALUES(name), color = VALUES(color), kind = VALUES(kind),
           updated_at = VALUES(updated_at), deleted_at = VALUES(deleted_at),
           device_id = VALUES(device_id), rev = VALUES(rev)`,
        [doc.id, doc.name, doc.color, doc.kind, doc.updatedAt, doc.deletedAt, doc.deviceId, rev]
      )
    },
    writeView: async (doc, rev) => {
      await connection.query(
        `INSERT INTO views (id, name, filter_json, sort_order, created_at, updated_at, deleted_at, device_id, rev)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON DUPLICATE KEY UPDATE
           name = VALUES(name), filter_json = VALUES(filter_json), sort_order = VALUES(sort_order),
           created_at = VALUES(created_at), updated_at = VALUES(updated_at),
           deleted_at = VALUES(deleted_at), device_id = VALUES(device_id), rev = VALUES(rev)`,
        [
          doc.id, doc.name, JSON.stringify(doc.filter), doc.sortOrder, doc.createdAt,
          doc.updatedAt, doc.deletedAt, doc.deviceId, rev
        ]
      )
    },
    nextRev: async () => {
      await connection.query('UPDATE sync_counter SET rev = LAST_INSERT_ID(rev + 1) WHERE id = 1')
      const [rows] = await connection.query<Array<RowDataPacket & { rev: number }>>(
        'SELECT LAST_INSERT_ID() AS rev'
      )
      return Number(rows[0]?.rev ?? 0)
    },
    maxRev: async () => {
      const [rows] = await connection.query<Array<RowDataPacket & { rev: number }>>(
        'SELECT rev FROM sync_counter WHERE id = 1'
      )
      return Number(rows[0]?.rev ?? 0)
    },
    since: async (cursor) => {
      const [taskRows] = await connection.query<Array<RowDataPacket & { id: string }>>(
        'SELECT id FROM tasks WHERE rev > ? ORDER BY rev ASC',
        [cursor]
      )
      const [tagRows] = await connection.query<Array<RowDataPacket & { id: string }>>(
        'SELECT id FROM tags WHERE rev > ? ORDER BY rev ASC',
        [cursor]
      )
      const [viewRows] = await connection.query<Array<RowDataPacket & { id: string }>>(
        'SELECT id FROM views WHERE rev > ? ORDER BY rev ASC',
        [cursor]
      )
      const tasks: TaskDoc[] = []
      for (const row of taskRows) {
        const doc = await taskDoc(row.id)
        if (doc) tasks.push(doc)
      }
      const tags: TagDoc[] = []
      for (const row of tagRows) {
        const doc = await tagDoc(row.id)
        if (doc) tags.push(doc)
      }
      const views: ViewDoc[] = []
      for (const row of viewRows) {
        const doc = await viewDoc(row.id)
        if (doc) views.push(doc)
      }
      return { tasks, tags, views }
    },
    getTask: (id) => taskDoc(id),
    getTag: (id) => tagDoc(id),
    getView: (id) => viewDoc(id)
  }
}
