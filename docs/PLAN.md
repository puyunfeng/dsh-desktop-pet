# DSH 唤醒灯：状态桥插件 + 自动安装/启动 + KMP 悬浮层

> 实现计划（已确认）  
> 目标环境：DeepSeek Harness Desktop `0.2.2-rc.5`，macOS arm64 + Windows x64

## 1. 目标

构建两个独立、可分别测试的部分：

1. `plugin/`：DSH Host 插件。
   - 只读监听会话事件，维护状态；
   - 通过本机 HTTP 与桌面程序双向通信；
   - 插件加载时检查、安装（默认本地构建产物；可选远程下载）并启动桌面程序；
   - 用户主动退出桌面程序后，本次 DSH 运行期间不主动拉起，直到再次出现人介入状态。
2. `desktop/`：KMP 桌面程序，macOS/Windows 原生 UI（不共享 UI）：
   - 红框：需要人介入；绿框：任务完成；边框内部毛玻璃颜色跟随边框，透明度可配置；每个任务一个悬浮圆灯（Material 3 风格 + 圆内立体渐变），黄=执行中、红=需介入、绿=完成，默认 10 px、圆内序号默认关闭（可开启）、圆灯头顶标题默认关闭（可开启，显示 session title 或 cwd 目录名）；队列整体带灰色圆角框与深灰填充，圆角按 49 px→12 px 等比缩放；多个圆灯无间隙紧挨，可横向或竖直排列，并可统一自定义像素大小（10–160 px）；圆灯支持呼吸式闪烁（透明度 1.0↔0.55，1.6s），黄/红/绿可分别配置，红色默认开启；
   - 圆灯/边框可独立显示、隐藏并持久化；两种图层可单独存在、同时存在或都关闭；队列隐藏时记住“一直/仅介入时”模式，重新打开时恢复；横/竖排列、圆灯大小（小/中/大）可切换并持久化；
   - 人介入时对应圆灯为红色，边框同为红色；
   - 两个悬浮层都是独立 OS 窗口，置顶、跨 Space/全屏，边框点击穿透。

通信不因“启动/安装”而退化：

- 桌面程序 → 插件：`hello`、状态轮询（兼心跳）、`goodbye`、命令确认；
- 插件 → 桌面程序：状态快照、`commands`（布局/尺寸/显隐/队列/闪烁/标题/重连等）、安装/启动状态诊断。

## 2. 已核实事实

- DSH `0.2.2-rc.5`，Desktop profile；安装在 `app.asar` 内。
- 可参考的已安装实现：`dsh-traffic-light`（Host 事件投影 + 状态文件 + 自动启动 Electron），只借鉴模式，不依赖。
- 事件/API：
  - `session/event`：`turn/start`、`turn/end`（`completed`/`aborted`/`blocked`/`error`/`max-tokens`/`interrupted`/`forked`）、`approval/asked`、`approval/decided`、`tool/call`、`tool/result`；
  - `user-questions/request`：agent 作用域 waterfall；`ask_user_question` 与 `exit_plan_mode`（计划审阅）都经过它；`ctx.on(..., { prepend: true })` 包装 `next()` 观察开始/结束；
  - `ctx.on` 支持 `prepend`，监听随插件卸载自动清理。
- 现有脚手架问题：`jvm("windows")` 与 `jvmMain` 目录不匹配，需改为 `jvm()`；无 Gradle wrapper；占位代码。
- 工具链：JDK 17；Xcode 27.2 / Swift 6.4；`xcode-select` 指向 CommandLineTools，脚本需显式 `DEVELOPER_DIR`。
- 版本矩阵：Kotlin 2.4.21、Gradle 9.6.0（KGP 支持 7.6.3–9.7.0）、Compose MP 1.13.0、KMP-ObservableViewModel 1.1.0、KMP-NativeCoroutines 1.0.7、coroutines 1.10.1、serialization 1.9.0、Ktor 3.6.2、JNA 5.19.1。
- 分发选择（已确认）：默认本地构建产物；远程下载/安装能力完整实现但默认关闭。

## 3. 架构与数据流

```text
DSH Host
  session/event ─┐
  user-questions/request ─┤
                  ▼
         StateProjection（纯内存）
                  ▼
 ┌──────── 127.0.0.1 HTTP bridge ────────┐
 │  /v1/state  /v1/hello  /v1/goodbye    │
 │  /v1/commands/ack  /v1/health         │
 └───────────────▲───────────────────────┘
                 │ 500ms 轮询 + 生命周期事件
        DesktopManager（安装/启动/客户端登记）
                 │
                 ├─ local: ~/.dsh/dsh-wakelamp/dist → ~/.dsh/dsh-wakelamp/app/<version>
                 └─ remote(可选): manifest → HTTPS tar.gz → SHA-256 → 安装
                 │
                 ▼ spawn detached
        唤醒灯程序（macOS AppKit/SwiftUI / Windows Compose）
                 ▼
           WakeLampUiState → 悬浮窗
```

- 插件加载即检查/安装/启动；启动失败不阻塞 DSH，重试受冷却限制。
- 插件卸载/DSH 退出不杀桌面程序；桌面程序显示未连接并继续重试。
- 桌面程序继续通过 HTTP 与插件通信，启动器不替代状态桥。
- 契约权威文档：`docs/protocol.md`。

## 4. 通信契约 v1

### 4.1 发现文件

`~/.dsh/dsh-wakelamp/bridge.json`（`DSH_HOME` 优先；桌面程序支持 `DSH_WAKELAMP_BRIDGE_FILE` 覆盖）：

```json
{
  "version": 1,
  "host": "127.0.0.1",
  "port": 47821,
  "token": "base64url-32-bytes",
  "pid": 12345,
  "updatedAt": 1796997277401
}
```

- `0700` 目录、`0600` 文件、tmp+rename 原子写；每 10s 刷新 `updatedAt`；正常卸载删除自己的文件。
- token 每次插件加载重新生成。

### 4.2 端点

所有端点：仅监听 `127.0.0.1`，`Authorization: Bearer <token>`，无 CORS 头，`Cache-Control: no-store`。

| 方法/路径 | 方向 | 作用 |
|---|---|---|
| `POST /v1/hello` | app → plugin | 客户端登记：`{protocol, clientId, appVersion, platform, pid}`；返回 `{protocol, serverTime, completionHoldMs, commands: []}` |
| `GET /v1/state` | app → plugin | 拉取状态；带 `X-DSH-Wakelamp-Client: <clientId>`，同时刷新心跳 |
| `POST /v1/goodbye` | app → plugin | 用户退出前 best effort 通知；插件标记 `userClosed` |
| `POST /v1/commands/ack` | app → plugin | `{clientId, commandId}` 确认执行 |
| `GET /v1/health` | 诊断 | 插件 pid、安装状态、启动状态、在线客户端列表；不返回会话内容 |

### 4.3 `GET /v1/state` 响应

```json
{
  "protocol": 1,
  "seq": 12,
  "generatedAt": 1796997277401,
  "runningCount": 2,
  "attentionCount": 1,
  "completion": { "at": 1796997270000, "remainingMs": 7312 },
  "commands": [],
  "tasks": [
    { "id": "session-a", "title": "修复悬浮标题", "state": "running", "remainingMs": 0 },
    { "id": "session-b", "title": "检查桌面端", "state": "attention", "remainingMs": 0 }
  ]
}
```

- `runningCount`：正在执行 turn 的根会话数（`session.header.origin !== "subagent"`）。
- `attentionCount`：存在任意介入原因的会话数（含子代理）。
- `completion`：最近一次成功根 turn；`remainingMs` 服务端计算；过期后 `null`。
- `commands`：v1 支持布局/尺寸/队列位置与显隐/毛玻璃透明度/序号与标题显隐/闪烁/重连。
- `tasks` 包含任务 ID、session title（回退 cwd 目录名）、状态与完成剩余时间；不包含提示词、模型输出、工具参数/结果。未知字段忽略；`protocol != 1` 视为未连接。

## 5. 插件实现

### 5.1 文件

```text
plugin/
  package.json            # @local/dsh-wakelamp-bridge, type=module, dsh.bundle.patch
  cordis.patch.yml
  index.js                # apply + 事件接线
  config.js               # 默认值/校验/~/展开
  projection.js           # 纯状态机
  server.js               # HTTP 服务、鉴权、客户端登记、命令队列
  desktop/
    manager.js            # 安装/启动/退出/冷却/单实例协调
    install.js            # local / remote 安装源、校验、原子安装
    launch.js             # macOS open / Windows spawn detached
  manifest.js             # manifest 读取与平台选择
  paths.js                # 发现文件、安装目录、dist 目录
  locale/en.json, zh.json
  docs/DETAIL.md
  icon.svg
  test/*.test.js
  tools/mock-bridge.js
  README.md
```

### 5.2 事件投影

- `running: Set<sessionId>`（根会话）
- `attention: Map<sessionId, Set<reasonKey>>`
- `completion: { at } | null`
- `seq`

| 触发 | 处理 |
|---|---|
| `turn/start`，根会话 | `running.add(sessionId)` |
| `turn/end`，根会话 | `running.delete`；`completed` 记录完成时间；其他原因不产生绿框 |
| `turn/end`，任意会话 | 清空该会话所有 attention reason |
| `approval/asked` | 加入 `approval:<id>` |
| `approval/decided` | 移除 `approval:<id>` |
| `tool/call` 且 `name ∈ {ask_user_question, exit_plan_mode}` | 加入 `tool:<callId>`（兜底） |
| `tool/result` | 移除 `tool:<source.callId>` |
| `user-questions/request` | 加入 `question:<sessionId>`，`await next()`，`finally` 移除 |
| 启动 bootstrap | 从 live agents 补 running；扫描当前 turn 的未决审批 |
| 重复 `seq` | 忽略 |

- attention 用“每会话原因集合”，双来源不重复；`turn/end` 兜底清理。
- 只读，不写 session 事件。
- `attentionCount` 从 0→>0 时通知 DesktopManager 处理“再次介入拉起”。

### 5.3 服务与生命周期

- `apply(ctx, config)`：`inject = ['agents','sessions']`。
- 端口默认 47821，冲突时递增最多 20 次；成功后写发现文件。
- `ctx.effect` 清理：关闭 HTTP server、清理定时器、删除发现文件。
- 失败只记 `ctx.logger` 警告。
- 配置项：`port`、`completionHoldMs`、`bridgeFile`、`launch.{onLoad,relaunchOnNextAttention,cooldownMs,maxAttemptsPerHour}`、`install.{source,localRoot,manifestUrl,managedRoot,executable,allowInsecureLocalhost}`。

### 5.4 安装

统一 manifest：

```json
{
  "version": "1.0.0",
  "platforms": {
    "macos-arm64": { "path": "macos-arm64/DSH Wake Lamp.tar.gz", "sha256": "…", "kind": "tar.gz" },
    "windows-x64": { "url": "https://…/windows-x64.tar.gz", "sha256": "…", "kind": "tar.gz" }
  }
}
```

- local 默认：读 `~/.dsh/dsh-wakelamp/dist/manifest.json`，校验 SHA-256，解压到 staging，原子 rename 到 `~/.dsh/dsh-wakelamp/app/<version>`。
- remote 可选：HTTPS manifest + tar.gz，校验 SHA-256、大小上限；默认关闭（v1 不做下载自动重试，失败后由下一次启动/介入重试）。
- 系统 `tar`，参数数组、不过 shell；解压前拒绝绝对路径/`..`。
- macOS 安装后 best effort 清除 quarantine。
- 锁文件防并发；失败清理 staging；状态暴露到 `/v1/health`。
- `install.executable` 直接指定可执行文件/目录，跳过安装（开发模式）。

### 5.5 启动/退出/再次拉起

- 插件加载后 `ensureRunning("startup")`：已有在线客户端 → 不重复；无安装 → 安装；然后 detached 启动。
- macOS `spawn("open", ["-a", appPath])`；Windows `spawn(exe, [], { detached:true, stdio:"ignore" })`。
- `goodbye` → `userClosed=true`；空闲期不拉起；下一次 attention 0→>0 → 拉起一次。心跳超时只把客户端视为离线（v1 不主动置 `userClosed`）。
- 冷却 + 每小时次数上限，避免崩溃循环。
- 单实例：macOS `NSRunningApplication` 按 bundle id；Windows 锁文件。
- 插件卸载不杀桌面程序。

### 5.6 插件测试

- projection：turn 生命周期、子代理排除、审批配对、双来源去重、turn-end 清理、bootstrap、重复 seq、`remainingMs`、attention 迁移。
- server：401/200/404/405、400/413、hello/goodbye/ack、health、发现文件清理；端口回退与心跳超时目前仅手工验证。
- install：local/remote、sha 失败、路径穿越、原子安装；归档超限与下载重试未自动化。
- launch：fake 可执行、冷却（含失败尝试）、userClosed 抑制、attention 重启；进程级单实例未自动化。

## 6. Web 控制台

插件详情页增加“唤醒灯配置”动作，打开 DSH Web 服务上的 `/dsh-wakelamp/admin`：

- 状态：桥接、客户端、任务、安装/启动、测试模式；
- 设置：横/竖排列、自定义 10–160 px 尺寸、边框/悬浮队列独立开关、队列位置与显示模式、边框毛玻璃透明度、球内序号/头顶标题、黄/红/绿闪烁；通过 `/v1/state` 命令队列下发给桌面程序；
- 测试：空闲/运行 1/运行 2/介入/完成/混合/清除，只覆盖快照；
- 闪烁：黄/红/绿分别开关，呼吸式透明度动画，设置持久化；绿色毛玻璃随鼠标移动消失。
- 队列位置：悬浮可拖动 / 状态栏中间（macOS 顶部居中、Windows 任务栏上方居中），切换回悬浮时恢复右下角。
- 管理 API 使用页面内嵌的每进程 token；
- client 半部新增后需重启 DSH 一次加载客户端模块图。

## 7. KMP 桌面程序

### 6.1 版本与构建基线

| 组件 | 版本 |
|---|---|
| Kotlin | 2.4.21 |
| Gradle wrapper | 9.6.0 |
| Compose Multiplatform | 1.13.0 |
| KMP-ObservableViewModel | 1.1.0 |
| KMP-NativeCoroutines | 1.0.7 |
| kotlinx-coroutines | 1.10.1 |
| kotlinx-serialization-json | 1.9.0 |
| Ktor client core + CIO + Darwin | 3.6.2 |
| JNA / jna-platform | 5.19.1 |
| JDK | 17 |
| macOS 部署目标 | 14.0 |

构建修正：`jvm("windows")` → `jvm()`；生成 wrapper；`ExperimentalObjCName` opt-in；`jvmMain` 加 `kotlinx-coroutines-swing`；删除占位代码。

### 6.2 shared 模块（无 UI）

```text
commonMain/wakelamp/
  protocol/BridgeWire.kt
  bridge/FileBridgeDiscovery.kt
  bridge/BridgeApi.kt
  bridge/Platform.kt
  state/WakeLampUiState.kt           # WakeLampUiState / TaskLamp / WidgetLayout / QueueVisibility / QueuePlacement
  state/WakeLampController.kt        # 逐任务映射、尺寸/队列/闪烁持久化
  WakeLampViewModel.kt
  settings/WakeLampPreferences.kt
commonTest/...
jvmMain/...    # user.home、Preferences、Ktor CIO
macosMain/...  # NSHomeDirectory/NSUserDefaults、Ktor Darwin
```

- `WakeLampController`：连接/轮询/hello/goodbye/ack；500ms 轮询；失败重发现；状态归约（红优先）。
- `WakeLampViewModel`：`ObservableViewModel.MutableStateFlow` + `@NativeCoroutinesState`；无参构造器；controller 跑在 `viewModelScope`。
- 路径：`DSH_WAKELAMP_BRIDGE_FILE` → `DSH_HOME/...` → `~/.dsh/...`。
- 偏好：JVM `java.util.prefs`；macOS `NSUserDefaults`。
- UI 规则：`showFrame && frameMode != None`；队列可见性由 `always`（有任务即显示）/ `attention`（有红任务才显示）/ `hidden` 三态决定；`hidden` 只影响队列图层，边框仍独立显示；红优先。

### 6.3 Windows UI

- Compose Desktop；透明无边框全屏边框窗 + 多任务圆灯堆叠（横/竖）+ 托盘。
- JNA `WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE`。
- 每个任务一个 M3 风格立体圆灯；默认 10 px、序号/标题关闭；灰色圆角外框+深灰填充；横/竖排列、自定义尺寸、状态栏中间；可拖动、右键菜单、位置持久化。
- 单实例文件锁；退出停 VM。

### 6.4 macOS UI

- Swift Package 可执行 + 脚本组装 `.app`（无 Xcode 工程）。
- AppKit 边框窗 + SwiftUI 多任务圆灯堆叠；毛玻璃窗口层级 24、边框 25、队列 26；绿色毛玻璃鼠标移动即隐藏；KMP-ObservableViewModel + KMP-NativeCoroutines。
- 菜单栏勾选项；单实例 `NSRunningApplication`；`LSUIElement`、本地网络 ATS。
- `scripts/{build,run,package}.sh`。

### 6.5 独立测试

`plugin/tools/mock-bridge.js`：独立发现文件、hello/state/goodbye/commands、循环状态时间线；桌面程序用 `DSH_WAKELAMP_BRIDGE_FILE` 指向它。

## 7. 验收

- 插件测试全绿；服务端 200/401/404/405 正确。
- 删除 managed 目录 → 插件安装并启动；用户退出后空闲不拉起，下一次介入拉起一次。
- 2 个根会话运行 → 两个黄灯圆（序号 1/2）；其中一个需介入 → 该圆变红 + 红框；完成后该任务显示绿灯 10s；多个圆可横/竖排列。
- 圆灯/边框独立开关、任意组合（仅边框/仅队列/两者/都关闭）并持久化；横/竖排列、统一大小切换、持久化；人介入时对应圆灯与边框同为红色。
- 关闭 DSH 页面/切 Space/全屏后悬浮层仍在；DSH 退出后桌面程序显示未连接。
- 桌面程序可用 mock 独立运行；插件测试不依赖桌面程序。
- 插件与桌面程序的 hello/心跳/goodbye/命令确认双向通道工作。

## 8. 假设/非目标

- DSH 单实例、单 profile；macOS arm64；v1 主屏。
- 默认本地安装；远程下载默认关闭。
- 插件加载即启动；用户退出后仅新介入拉起。
- 绿框仅表示成功完成；失败/中止不显示。
- 计时提问超时后清红；不追踪“continued”。
- 非目标：DSH 页面内 UI、自动更新、SSE、登录自启动、公证、多机同步。

## 9. 风险

| 风险 | 缓解 |
|---|---|
| 自动启动骚扰/循环 | 仅加载一次 + 新介入拉起 + 冷却/次数上限 + 单实例 |
| 安装路径在插件安装后不可见 | 发布脚本复制到 `~/.dsh/dsh-wakelamp/dist` |
| 远程下载安全 | HTTPS + SHA-256 + 大小上限 + tar 校验 + staging + 默认关闭 |
| DSH 事件差异 | 投影集中；tool+waterfall 双来源 + turn/end 兜底 |
| KMP 版本矩阵 | 固定版本；先做最小 shared/SwiftUI spike |
| 原生构建慢/工具链 | 单独构建 framework；显式 DEVELOPER_DIR |
| Windows 透明/穿透 | JNA 集中；真机清单；保守回退 |
| 全屏透明窗性能 | 简单绘制；窗口常驻 |
