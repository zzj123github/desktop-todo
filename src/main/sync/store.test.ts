import { mkdtempSync, rmSync } from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import { closeDatabase, getDb, openDatabase } from '../db'
import { createTag } from '../repo/tags'
import { createTask, deleteTask, getTask, listTasks } from '../repo/tasks'
import { applyRemote, collectPending, markBaselinePulled, prepareBaselinePull } from './store'
import type { SyncResponse } from '../../shared/syncEngine'

let tempDir = ''

afterEach(() => {
  closeDatabase()
  if (tempDir) rmSync(tempDir, { recursive: true, force: true })
  tempDir = ''
})

function openTemp(): void {
  tempDir = mkdtempSync(path.join(os.tmpdir(), 'desktop-todo-sync-'))
  openDatabase({ dbPath: path.join(tempDir, 'data.db') })
}

describe('本地同步存储', () => {
  it('删除任务留下墓碑，列表里看不到，待上传里还有', () => {
    openTemp()
    const task = createTask({ title: '待删', links: [{ target: 'https://example.com' }] })
    deleteTask(task.id, 50)
    expect(getTask(task.id)).toBeNull()
    expect(listTasks()).toEqual([])
    const deviceId = 'device-test'
    const pending = collectPending(getDb(), deviceId)
    expect(pending.tasks.map((item) => item.id)).toContain(task.id)
    expect(pending.tasks.find((item) => item.id === task.id)?.deletedAt).toBe(50)
  })

  it('较新的远端任务写入本地，较旧的远端不覆盖未同步修改', () => {
    openTemp()
    const tag = createTag({ name: '工作', kind: 'project' })
    const local = createTask({ title: '本地', projectId: tag.id }, 1_000)
    const remote: SyncResponse = {
      cursor: 3,
      tags: [],
      views: [],
      tasks: [
        {
          id: 'remote-1',
          title: '来自另一台',
          note: '',
          status: 0,
          priority: 2,
          dueAt: null,
          createdAt: 2_000,
          updatedAt: 2_000,
          completedAt: null,
          sortOrder: 1,
          deletedAt: null,
          projectId: tag.id,
          tagIds: [],
          links: [{ id: 'link-1', kind: 'url', target: 'https://example.com/a', display: 'a', sortOrder: 0 }],
          deviceId: 'device-b'
        },
        {
          id: local.id,
          title: '旧的远端',
          note: '',
          status: 0,
          priority: 0,
          dueAt: null,
          createdAt: 1_000,
          updatedAt: 500,
          completedAt: null,
          sortOrder: 0,
          deletedAt: null,
          projectId: null,
          tagIds: [],
          links: [],
          deviceId: 'device-b'
        }
      ]
    }
    applyRemote(getDb(), remote, 'device-a', new Map())
    const titles = listTasks().map((item) => item.title)
    expect(titles).toHaveLength(2)
    expect(titles).toContain('来自另一台')
    expect(titles).toContain('本地')
    expect(getTask('remote-1')?.links[0]?.target).toBe('https://example.com/a')
    expect(getTask(local.id)?.title).toBe('本地')
  })

  it('基线拉取不带本地旧数据，同 id 以线上为准', () => {
    openTemp()
    const local = createTask({ title: '只在这台电脑' }, 5_000)
    deleteTask('gone', 40)
    expect(prepareBaselinePull(getDb())).toBe(true)
    const pending = collectPending(getDb(), 'device-a')
    expect(pending.cursor).toBe(0)
    expect(pending.tasks).toEqual([])
    expect(pending.tags).toEqual([])
    expect(pending.views).toEqual([])
    applyRemote(
      getDb(),
      {
        cursor: 3,
        tags: [],
        views: [],
        tasks: [
          {
            id: local.id,
            title: '线上标题',
            note: '',
            status: 0,
            priority: 0,
            dueAt: null,
            createdAt: 1_000,
            updatedAt: 1_000,
            completedAt: null,
            sortOrder: 0,
            deletedAt: null,
            projectId: null,
            tagIds: [],
            links: [],
            deviceId: 'device-b'
          }
        ]
      },
      'device-a',
      new Map(),
      true
    )
    markBaselinePulled(getDb())
    expect(getTask(local.id)?.title).toBe('线上标题')
    expect(prepareBaselinePull(getDb())).toBe(false)
    expect(collectPending(getDb(), 'device-a').tasks).toEqual([])
  })

  it('远端任务引用本地没有的标签时仍写入，不因外键回滚', () => {
    openTemp()
    applyRemote(
      getDb(),
      {
        cursor: 5,
        tags: [],
        views: [],
        tasks: [
          {
            id: 'phone-1',
            title: '更新测试进度',
            note: '',
            status: 0,
            priority: 0,
            dueAt: null,
            createdAt: 1_000,
            updatedAt: 2_000,
            completedAt: null,
            sortOrder: 0,
            deletedAt: null,
            projectId: 'tag-not-here',
            tagIds: ['tag-not-here'],
            links: [],
            deviceId: 'device-b'
          }
        ]
      },
      'device-a',
      new Map(),
      true
    )
    expect(getTask('phone-1')?.title).toBe('更新测试进度')
    expect(listTasks().map((item) => item.id)).toContain('phone-1')
  })
})
