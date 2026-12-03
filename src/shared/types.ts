/**
 * shared · 跨层类型
 * Contract: docs/09-PROJECT-STRUCTURE.md §2.2 / §6.1 · docs/04-TECH-PLAN.md §IPC
 * 纯类型模块：main / preload / renderer 共用。禁止运行时代码、禁止 import electron / node / 任何实现模块。
 */

export type LinkKind = 'url' | 'folder' | 'file'

export interface LinkDTO {
  id: string
  taskId: string
  kind: LinkKind
  target: string
  display: string
  sortOrder: number
  lastCheckedAt: number | null
}

export type TaskStatus = 0 | 1
export type TaskPriority = 0 | 1 | 2 | 3

export interface TaskDTO {
  id: string
  title: string
  note: string
  status: TaskStatus
  priority: TaskPriority
  dueAt: number | null
  createdAt: number
  updatedAt: number
  completedAt: number | null
  sortOrder: number
  projectId: string | null
  tagIds: string[]
  links: LinkDTO[]
}

export type TagKind = 'project' | 'tag'

export interface TagDTO {
  id: string
  name: string
  color: string
  kind: TagKind
  /** 未完成任务数（管理弹窗 / 左栏计数） */
  pendingCount?: number
}

export interface TagListsDTO {
  tags: TagDTO[]
  projects: TagDTO[]
}

export type FilterDateMode = 'any' | 'today' | 'tomorrow' | 'week' | 'overdue' | 'custom'

export interface FilterDate {
  mode: FilterDateMode
  /** custom 模式的本地日期键 YYYY-MM-DD */
  from?: string
  to?: string
}

export interface FilterDTO {
  status: 'todo' | 'done' | 'all'
  date: FilterDate
  tagIds: string[]
  priorities: TaskPriority[]
  keyword: string
}

export interface SavedViewDTO {
  id: string
  name: string
  filter: FilterDTO
  sortOrder: number
  createdAt: number
}

export interface WidgetBounds {
  x: number
  y: number
  width: number
  height: number
  /** 位置所属显示器；多显示器恢复位置时使用 */
  displayId?: number
}

export type SettingsKey =
  | 'alwaysOnTop'
  | 'opacity'
  | 'launchAtLogin'
  | 'globalShortcuts'
  | 'lastViewId'
  | 'widgetBounds'
  | 'capsuleBounds'
  | 'managerBounds'
  | 'capsule'
  /** 日期选择器快捷时间使用统计：Record<'HH:mm', number> */
  | 'timeUsage'

export type OpenReason = 'missing' | 'unreachable' | 'blocked' | 'unsupported' | 'shell'

export interface OpenResult {
  ok: boolean
  error?: string
  reason?: OpenReason
  target?: string
}

export interface TagDeleteResult {
  ok: true
  impact: { total: number; pending: number }
  record: TagDTO
  taskIds: string[]
}

export interface TaskLinkInput {
  id?: string
  target: string
  display?: string
}

export interface TaskCreateInput {
  title: string
  note?: string
  priority?: TaskPriority
  dueAt?: number | null
  tagIds?: string[]
  projectId?: string | null
  links?: TaskLinkInput[]
}

export interface TaskUpdatePatch {
  title?: string
  note?: string
  priority?: TaskPriority
  dueAt?: number | null
  tagIds?: string[]
  projectId?: string | null
  links?: TaskLinkInput[]
}

export interface AppInfo {
  version: string
  electron: string
  chrome: string
  node: string
  dataDir: string
  dbPath: string
  dbHealthy: boolean
  dbError?: string
}

/** 应用内提示的语义级别（与 Modal 的警示块样式对应） */
export type AppNoticeKind = 'info' | 'warning' | 'error'

/** 提示中的一条明细（如「Alt+H（显示/隐藏挂件）」） */
export interface AppNoticeItem {
  label: string
  detail?: string
}

/**
 * 应用内提示（主进程 → 渲染层 `app:notice` 事件）。
 * 用于替代启动阶段的系统原生对话框，统一应用内视觉；
 * 渲染层由 NoticeModal 展示，确认后回到原界面。
 */
export interface AppNotice {
  id: string
  kind: AppNoticeKind
  title: string
  message?: string
  items?: AppNoticeItem[]
  hint?: string
  acknowledgeLabel?: string
}

/**
 * 运行平台快照。preload 同步暴露 `process.platform`；shared 层只做类型，
 * 不 import electron / node，因此在这里列出与 NodeJS.Platform 一致的字面量联合供各层复用。
 */
export type DesktopPlatform =
  | 'aix'
  | 'android'
  | 'darwin'
  | 'freebsd'
  | 'haiku'
  | 'linux'
  | 'openbsd'
  | 'sunos'
  | 'win32'
  | 'cygwin'
  | 'netbsd'

/**
 * 完整窗口的自绘窗口按钮动作（docs/02 §窗口按钮、docs/08 §3.10）。
 * macOS 绿色按钮单击走全屏、⌥ 单击走缩放（= 最大化），因此最大化与全屏分开。
 */
export type WindowControlAction = 'minimize' | 'toggle-maximize' | 'toggle-fullscreen'

/** 完整窗口当前的窗口状态（渲染层据此切换最大化 / 还原图标与 aria-pressed） */
export interface WindowControlState {
  maximized: boolean
  fullscreen: boolean
}

export interface DesktopTodoApi {
  /** 当前运行平台（preload 启动时确定的只读快照，用于渲染层文案/快捷键适配） */
  platform: DesktopPlatform
  tasks: {
    list(input?: { filter?: FilterDTO; viewId?: string }): Promise<TaskDTO[]>
    create(input: TaskCreateInput): Promise<TaskDTO>
    update(input: { id: string; patch: TaskUpdatePatch }): Promise<TaskDTO>
    toggle(input: { id: string; done: boolean }): Promise<TaskDTO>
    delete(input: { id: string }): Promise<{ ok: true }>
  }
  links: {
    add(input: { taskId: string; target: string; display?: string }): Promise<LinkDTO>
    remove(input: { id: string }): Promise<{ ok: true }>
    open(input: { id?: string; target?: string; kind?: LinkKind }): Promise<OpenResult>
    relocate(input: { id: string }): Promise<{ ok: boolean; link?: LinkDTO }>
  }
  tags: {
    list(): Promise<TagListsDTO>
    create(input: { name: string; kind: TagKind; color?: string }): Promise<TagDTO>
    rename(input: { id: string; name: string }): Promise<TagDTO>
    delete(input: { id: string }): Promise<TagDeleteResult>
  }
  views: {
    list(): Promise<SavedViewDTO[]>
    save(input: { id?: string; name: string; filter: FilterDTO }): Promise<SavedViewDTO>
    delete(input: { id: string }): Promise<{ ok: true }>
  }
  settings: {
    get(input: { key: SettingsKey }): Promise<unknown>
    set(input: { key: SettingsKey; value: unknown }): Promise<{ ok: true }>
  }
  app: {
    showManager(): Promise<void>
    /** 显示桌面形态；collapsed 指定挂件/胶囊（完整窗口的「收起到…」入口使用） */
    showWidget(input?: { collapsed?: boolean }): Promise<void>
    toggleWidget(): Promise<void>
    quit(): Promise<void>
    getInfo(): Promise<AppInfo>
    openDataDir(): Promise<OpenResult>
    exportData(): Promise<{ ok: boolean; path?: string; canceled?: boolean }>
    importData(): Promise<{ ok: boolean; count?: number; canceled?: boolean }>
    syncStatus(): Promise<{ configured: boolean; lastOk: number | null; error: string | null }>
    syncNow(): Promise<{ configured: boolean; lastOk: number | null; error: string | null }>
  }
  widget: {
    /** 挂件内容高度变化时上报，主进程按内容收缩窗口（max 520，保持位置基准角） */
    setHeight(input: { height: number }): Promise<{ ok: true }>
    /** 挂件收起为胶囊 / 从胶囊展开 */
    setCollapsed(input: { collapsed: boolean }): Promise<{ ok: true }>
    /** 胶囊独立位置拖拽结束写回 */
    saveCapsulePosition(input: { x: number; y: number }): Promise<{ ok: true }>
    /** 胶囊拖动开始：主进程记录起始窗口位置（renderer 自绘拖动，见 Capsule.tsx） */
    beginDrag(): Promise<{ ok: true }>
    /** 胶囊拖动中：相对起点的位移（CSS px） */
    dragMove(input: { dx: number; dy: number }): Promise<{ ok: true }>
    /** 胶囊拖动结束：落盘位置 */
    endDrag(): Promise<{ ok: true }>
  }
  /** 完整窗口的自绘窗口按钮（最小化 / 最大化 / 关闭） */
  window: {
    minimize(): Promise<{ ok: true }>
    /** 最大化 ⇄ 还原 */
    toggleMaximize(): Promise<{ ok: true }>
    /** 全屏 ⇄ 退出全屏（macOS 绿色按钮单击） */
    toggleFullscreen(): Promise<{ ok: true }>
    getState(): Promise<WindowControlState>
    /** 窗口状态变化（最大化 / 全屏被系统或快捷键改变时同步图标） */
    onStateChange(cb: (state: WindowControlState) => void): () => void
  }
  editor: {
    /** 打开任务编辑弹窗（挂件内点击任务时使用；taskId 为空表示新建） */
    open(input?: { taskId?: string | null }): Promise<void>
    /** 关闭任务编辑弹窗 */
    close(): Promise<void>
    /** 渲染完成后上报内容高度：主进程按高度调整并居中窗口 */
    ready(input: { height: number }): Promise<{ ok: true }>
  }
  /** 应用内提示窗口（替代原生 dialog） */
  notice: {
    /** 用户确认当前提示：显示下一条或关闭提示窗口 */
    acknowledge(): Promise<{ ok: true }>
    /** 提示窗口测量内容高度后上报，主进程据此调整窗口并居中 */
    ready(input: { height: number }): Promise<{ ok: true }>
  }
  drop: {
    getPathForFile(file: File): string
  }
  on: {
    tasksChanged(cb: () => void): () => void
    settingsChanged(cb: (payload: { key: SettingsKey; value: unknown }) => void): () => void
    widgetCollapsed(cb: (payload: { collapsed: boolean }) => void): () => void
    navigate(cb: (payload: { viewId: string }) => void): () => void
    notice(cb: (notice: AppNotice) => void): () => void
  }
}
