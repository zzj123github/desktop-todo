# PROPOSAL v2.1 · Android App（个人待办）

> **状态：已确认（2026-11-29，用户原话：按推荐方案执行）· 已落地**
> 工程：`DeskTodoAndroid/` 1.0.0（debug）。安装页：https://114.132.50.18:8443/s6zxmFD98Bat2Ko9JGDbje
> 基线：`design/app/` v1.6（完整复制到 `design/proto-v2.1/app/` 作对照，未改动）
> 提案原型：`design/proto-v2.1/android/index.html`
> 截图：`design/proto-v2.1/screens/`
> 体验：`cd design && node server.mjs` → http://127.0.0.1:8765/proto-v2.1/android/index.html
> 确认前不改 `src/`、不改 `docs/` 规格、不改 `design/ui/tokens.css`、不创建 Android 工程、不上架。

## 1. 背景与目标

桌面版与 iOS 版已经按同一套暖纸 / 陶土橙视觉交付。本提案把「桌面待办」做成可安装的 Android App，交互先在原型里定稿，确认后再用本机已有的安卓打包环境（Corretto 17、Android SDK 35、Gradle、appfactory）实现并上传 APK。

设计血统不变：暖纸底、无纯黑纯白、陶土橙唯一强调色、衬线只用于展示级标题、1px 发丝线。**Android 与桌面共用 `design/ui/tokens.css`，不另造色系。**

## 2. 风格沿用与 Android 适配

| 维度 | 桌面基线 | Android 原型 | 说明 |
| --- | --- | --- | --- |
| 色板 | tokens.css 全套 | **完全一致** | 纸底、卡片、陶土 `#D97757`、逾期 `#C4553B`、链接 `#184F95` |
| 展示标题 | 衬线 29px | 衬线 **32px** | 仍只用衬线，不用 Roboto 另起一套 |
| 任务标题 / 元信息 | 13px / 10.5px | **15px / 12px** | 触控阅读 |
| 勾选 | 圆形 | **22px 圆形**，行高 ≥48dp | 点圆圈完成 |
| 任务行 | hover | **卡片组 + 发丝分隔**；按下 `--selected` | 无 hover 依赖 |
| 添加 | 输入框 | **中央陶土 FAB**（圆角 16） | Material 惯例，不占一个页签槽 |
| 导航 | 左栏 | **底栏四页签**，选中项陶土浅底胶囊 | 今天 / 视图 / 已完成 / 设置 |
| 弹层 | 居中 modal | **底部 Sheet**，顶圆角 28 + grabber | 点遮罩不关 |
| 滑动 | 无 | **右滑完成 / 左滑删除** | 与点圆圈并存；删除可撤销 |
| 进度环 | 40/34/26 | 同 | 环内百分比留白规则沿用 |

交互规则沿用基线：点遮罩不关弹层、Esc / 取消 / 保存关闭、删除保留撤销、逾期按到期时刻比较（同一天内已过时间也算逾期）。

## 3. 信息架构：桌面三形态 → Android 映射

| 桌面形态 | Android 等价物 | 原型场景 |
| --- | --- | --- |
| 完整窗口 | **App 本体** | `App` |
| 桌面挂件（352 宽清单） | **主屏幕小组件**：小尺寸进度摘要 + 中尺寸今日 3 行 | `主屏幕` |
| 收起胶囊（284×54） | **通知栏卡片**：今天待办数、逾期数、接下来一项 | `通知` |

底栏：**今天 / 视图 /（FAB）/ 已完成 / 设置**。功能与已确认的 iOS 五槽相同，加号从页签改成浮在底栏中央的 FAB。

- **今天**：今天到期 + 已逾期；大标题 + 日期副行 + 进度环；状态 Tab；待办卡片组 + 已完成折叠组；搜索。
- **视图**：清单（今天 / 收件箱 / 已逾期 / 即将到期 / 已完成）+ 项目 + 标签；分区标题右侧 pencil 进入管理。点一项进入列表，左上角返回。
- **FAB**：添加任务 Sheet。自然语言输入（`明天 9:00 写周报 #会议 !高`）识别日期、标签、优先级。
- **已完成**：已完成清单。
- **设置**：到期通知 / 声音 / 完成振动、项目与标签、导出 JSON、重置、小组件入口、使用说明。

## 4. 关键交互（原型内可点）

- 添加：多行输入自动增高，回车保存，实时解析 chips；日期展开内嵌日历（周一开头、今天陶土描边、选中陶土实底、过去置灰、时/分 + 快捷时间）。
- 编辑：点任务行打开 Sheet（标题 / 备注 / 项目 / 标签 / 优先级 / 日期时间 / 链接）；底部删除 + 取消 + 保存。
- 完成：点圆圈，或向右滑过阈值。
- 删除：向左滑过阈值，或编辑页删除；toast 可撤销。关联任务的项目/标签删除先二次确认。
- 筛选：日期 / 项目 / 标签 / 优先级 / 关键词，可叠加、有 chips、可清除。
- 小组件与通知：点按直达 App「今天」。体验条切换三个场景。

## 5. 状态与数据结构

与桌面版同口径：`task{ id,title,notes,proj,tags[],prio,due,links[],done,doneAt,created }`、`project{ id,name,color }`、`tag{ id,name }`。原型存浏览器 localStorage（key `desktopTodo.android.proto.v1`）。正式版纯本地 Room，**不与桌面版、iOS 版互相同步**。

## 6. 落地映射（确认后才做）

- 工程：仓库顶层 `DeskTodoAndroid/`，与 `DeskTodoiOS/` 并列，不改桌面 `src/`。
- 技术栈：**Kotlin + Jetpack Compose**，minSdk 26，targetSdk 35，Room，Glance 小组件，Notification 到期提醒。对齐本机已有工程（content-pulse-radar / LumiLock）的打包方式。
- JDK：`/Users/Admin1/android-tools/amazon-corretto-17.jdk`；SDK：`~/Library/Android/sdk`（platforms android-35）。
- 令牌：把 `tokens.css` 色板 / 圆角 / 字级收成一份 Kotlin 常量，组件禁止裸色值。衬线标题用 `serif`。
- 图标：陶土圆角方标 + 对勾，**PNG mipmap**（ipa-server 列表页需要光栅图标）。
- 上架：在 appfactory 登记 `projects/desktop-todo.yml`，`assembleDebug` 后把 APK 放到 `dist/`，用 `scripts/build_and_publish.py -p desktop-todo` 上传。安装页为 `{PUBLIC_URL}/{id}`。

## 7. 平台风险

- Glance 刷新受系统预算限制，通知文案以打开 App 时的数据为准，不承诺分钟级实时。
- 通知需要渠道与运行时权限；拒绝后 App 内逾期标红仍然有效。
- v1 为 debug APK，未签名上架商店；通过现有 ipa-server 分发，手机浏览器下载安装。
- 右滑 / 左滑与纵向滚动要互斥，阈值约 72px，避免误触。

## 8. 待确认问题

推荐答案写在括号里。回复「按推荐方案执行」即采用全部推荐值。

1. **导航**：底栏四页签 + 中央陶土 FAB，还是做成与 iOS 完全一样的五槽（加号也是一个页签）？（推荐：四页签 + FAB）
2. **小组件**：小 + 中，通知卡片对应胶囊。要不要再做 4×4 大组件？（推荐：v1 只做小 + 中 + 通知）
3. **深色模式**：v1 是否纳入？（推荐：仅浅色，与桌面基线一致）
4. **数据**：纯本地 Room，不与桌面 / iOS 同步？（推荐：是）
5. **滑动**：右滑完成、左滑删除，与点圆圈并存？（推荐：纳入）
6. **技术栈**：Kotlin + Jetpack Compose 原生，而不是 Capacitor 套壳？（推荐：Compose 原生）
7. **上架**：开发完成后用现有 appfactory 打 debug APK 并上传到现网分发？（推荐：是，仅在本提案确认并完成构建之后）

## 9. 验收要点（原型阶段）

- 三场景、四页签、添加 / 编辑 / 筛选 / 管理均可交互。
- 色板、圆角、字级取自 `tokens.css`。
- 逾期口径、今天口径、撤销、点遮罩不关，与桌面基线一致。
