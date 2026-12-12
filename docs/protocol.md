# 通信协议 v1

本协议连接两个独立进程：

- DSH Host 插件（生产者 + 本机服务）
- KMP 桌面程序（消费者 + 客户端）

协议只暴露任务 ID、session title（回退 cwd 目录名）、运行/介入/完成状态和完成剩余时间；不包含提示词、模型输出、工具参数或工具结果。

> 本版本的发现文件、请求头和管理路由使用 `dsh-wakelamp` 命名空间；协议载荷仍为 v1。旧命名空间的客户端不保证兼容。

## 1. 发现文件

路径解析顺序（插件与桌面程序一致）：

1. `DSH_WAKELAMP_BRIDGE_FILE` 环境变量（绝对路径）
2. `$DSH_HOME/dsh-wakelamp/bridge.json`
3. `~/.dsh/dsh-wakelamp/bridge.json`

内容：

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

- 插件以 `0700` 目录、`0600` 文件、tmp + rename 原子写入；POSIX 平台有效，Windows 上由用户目录 ACL 控制。
- 每 10 秒刷新 `updatedAt`。
- 正常关闭时仅删除仍属于本进程（token + pid 匹配）的文件。
- token 每次插件实例加载时重新生成。
- 桌面程序读取失败、版本不是 1、端口/token 非法时视为未连接并重试。

## 2. 鉴权与传输

- 仅监听 `127.0.0.1`。
- 所有端点要求：`Authorization: Bearer <token>`。
- 无 CORS 头；`Cache-Control: no-store`；`X-Content-Type-Options: nosniff`。
- 请求体上限 8 KiB；超大返回 413。
- 未知路径 404；方法不符 405（带 `Allow`）。

## 3. 端点

### 3.1 `POST /v1/hello`

桌面程序启动/重连后登记。

请求：

```json
{
  "protocol": 1,
  "clientId": "dsh-wakelamp-4cb78bb6",
  "appVersion": "1.0.0",
  "platform": "macos"
}
```

响应：

```json
{
  "protocol": 1,
  "serverTime": 1796997277401,
  "completionHoldMs": 10000,
  "commands": []
}
```

### 3.2 `GET /v1/state`

桌面程序每 500ms 轮询，同时作为心跳。建议带：

```text
X-DSH-Wakelamp-Client: <clientId>
```

响应：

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
    { "id": "session-b", "title": "检查桌面端", "state": "attention", "remainingMs": 0 },
    { "id": "session-c", "title": "构建插件", "state": "completed", "remainingMs": 8123 }
  ]
}
```

字段语义：

| 字段 | 含义 |
|---|---|
| `runningCount` | 正在执行 turn 的根会话数；`session.header.origin === "subagent"` 不计入 |
| `attentionCount` | 存在任意介入原因的会话数，含子代理 |
| `completion` | 最近一次成功根 turn；`remainingMs` 由服务端按 hold 时间计算；过期或没有则为 `null` |
| `commands` | 插件→桌面程序的单向指令；包含第 7 节列出的布局/尺寸/显隐/队列/闪烁/标题命令以及 `reconnect` |
| `tasks` | 每个活动任务一项；`title` 为 session title（回退项目目录名）；`state` 为 `running` / `attention` / `completed`；`remainingMs` 仅 `completed` 有意义 |
| `seq` | 逻辑状态变化时递增，便于测试/诊断 |

`tasks` 规则：

- 一个根会话的进行中 turn → 一项 `running`；
- 任意会话存在审批/提问 → 该项为 `attention`（优先于 running）；
- 根会话刚成功完成 → 一项 `completed`，在 hold 窗口内保留，过期后从列表移除；
- 子代理的进行中 turn 不产生 running 项，但其介入会产生 attention 项；
- `title` 取 DSH session title，尚未生成时回退到 session 的 cwd 目录名；超过 80 字符时截断到 80 字符；
- 数组顺序稳定（会话注册顺序），桌面程序按顺序横向/竖直排列；
- 旧插件不返回 `tasks` 时，桌面程序可用 `runningCount`/`attentionCount`/`completion` 合成兼容圆灯。

客户端规则：

- `protocol != 1` 视为未连接。
- 红优先：`attentionCount > 0` 时显示红框/红圈，即使 `completion` 仍有效。
- 绿框仅当 `completion.remainingMs > 0` 且无 attention。
- 断开时清空计数、隐藏悬浮层。

### 3.3 `POST /v1/goodbye`

桌面程序退出前 best effort 发送：

```json
{ "clientId": "dsh-wakelamp-4cb78bb6", "reason": "quit" }
```

响应 204。插件标记 `userClosed`，本次 DSH 运行期间不再主动拉起；下一次 attention 从 0 变为 >0 时允许拉起一次。

### 3.4 `POST /v1/commands/ack`

```json
{ "clientId": "dsh-wakelamp-4cb78bb6", "commandId": "uuid" }
```

响应 `{ "acknowledged": true }`。

### 3.5 `GET /v1/health`

仅用于诊断，返回：

```json
{
  "protocol": 1,
  "pid": 12345,
  "uptimeMs": 123456,
  "bridge": { "bridgeFile": "...", "port": 47821 },
  "install": { "state": "installed", "version": "1.0.0" },
  "launch": { "userClosed": false, "lastLaunchAt": 0, "attemptsLastHour": 1, "lastError": null },
  "clients": [{ "clientId": "...", "lastSeen": 1796997277401 }]
}
```

## 4. 安装清单

插件默认从本地构建产物安装；远程模式需显式开启。

```json
{
  "version": "1.0.0",
  "platforms": {
    "macos-arm64": {
      "path": "macos-arm64/DSH Wake Lamp.tar.gz",
      "sha256": "64-hex",
      "kind": "tar.gz"
    },
    "windows-x64": {
      "url": "https://example.com/windows-x64.tar.gz",
      "sha256": "64-hex",
      "kind": "tar.gz"
    }
  }
}
```

- 本地模式：`path` 相对 `install.localRoot`；拒绝越界路径。
- 远程模式：只接受 HTTPS（测试可对 localhost 放宽）；`url` 可相对 manifest URL；强制 SHA-256。
- 安装到 `~/.dsh/dsh-wakelamp/app/<version>`，通过 staging + 原子 rename；`current.json` 记录入口。
- 解压前检查 tar 条目，拒绝绝对路径和 `..`。
- 支持 macOS `.app` 和 Windows `.exe` 递归查找。

## 5. 状态映射

| DSH 事件 | 效果 |
|---|---|
| `turn/start`，根会话 | running +1（按会话去重） |
| `turn/end`，`reason.kind=completed` | running -1，记录 completion |
| `turn/end`，其他原因 | running -1，不出绿 |
| `turn/end`，任意会话 | 清空该会话 attention |
| `approval/asked` / `approval/decided` | attention +1 / -1 |
| `tool/call`（`ask_user_question`、`exit_plan_mode`） / `tool/result` | attention 兜底 +1 / -1 |
| `user-questions/request` waterfall | attention +1（`question:<session>`），`finally` -1 |
| 启动 bootstrap | live agent 的 running 状态 + 当前 turn 内未决审批 |

同一会话的多个 attention 原因使用集合去重；`turn/end` 兜底清理。

## 6. 安全与隐私

- 只监听回环地址，token 每次插件加载轮换。
- 状态载荷包含任务 ID、session title 和 cwd 目录名（用于标题回退），不包含提示词、模型输出或工具参数。
- 发现文件 `0600`，目录 `0700`。
- 桌面程序不向任何远程地址发送状态。
- 远程安装只从配置的 HTTPS URL 下载，并校验 SHA-256。
- 安装包由发布者签名/公证不在 v1 范围内；本地构建产物模式不涉及网络。

## 7. Web 控制台（DSH Web 服务）

控制台页面由 DSH Web 服务提供，而不是桥接端口：

| 方法/路径 | 作用 |
|---|---|
| `GET /dsh-wakelamp/admin` | 控制台 HTML；内嵌每次进程生成的 admin token |
| `GET /dsh-wakelamp/api/status` | 当前快照、健康状态、测试模式、桥接端口 |
| `POST /dsh-wakelamp/api/test` | `{ "scenario": "idle\|running1\|running2\|attention\|completed\|mixed\|clear" }` |
| `POST /dsh-wakelamp/api/command` | 向桌面程序命令队列写入设置 |

管理 API 需要请求头 `X-DSH-Wakelamp-Admin: <token>`（页面从 HTML 中读取）。页面与 API 只在本机 DSH Web 服务中提供。

命令类型：

```json
{ "type": "set-layout", "value": "horizontal" | "vertical" }
{ "type": "set-size", "value": "64" }
{ "type": "set-visibility", "showFrame": true }
{ "type": "set-queue-visible", "showQueue": true }
{ "type": "set-queue-visibility", "value": "always" | "attention" | "hidden" }
{ "type": "set-queue-placement", "value": "floating" | "status" }
{ "type": "set-blink", "blinkRunning": true, "blinkAttention": true, "blinkCompleted": false }
{ "type": "set-index", "showIndex": false }
{ "type": "set-task-title", "showTitle": false }
{ "type": "set-glass-opacity", "value": "0.15" }
{ "type": "toggle-frame" }
{ "type": "cycle-queue-visibility" }
{ "type": "toggle-badge" }
{ "type": "cycle-queue-placement" }
{ "type": "reconnect" }
```

`toggle-badge` 是 `cycle-queue-visibility` 的旧别名；`cycle-queue-placement` 在悬浮/状态栏之间切换。命令进入 `GET /v1/state` 的 `commands` 数组；桌面程序应用后通过 `/v1/commands/ack` 确认。`set-size` 接受 10–160 的逻辑像素值（Windows 为 dp、macOS 为 pt）并统一所有圆灯，也保留 `small/medium/large` 快捷值。`set-visibility.showFrame` 控制屏幕边缘边框，`set-queue-visible.showQueue` 控制悬浮队列，两者互相独立，可只开其一或同时开启。`set-queue-visibility` 的 `always` 表示有任务就显示，`attention` 表示仅存在需要介入的任务时显示，`hidden` 表示隐藏队列（等价于 `set-queue-visible: false`）；队列重新打开时会恢复上次的 `always/attention` 模式。`cycle-queue-visibility` 按 一直→仅介入时→隐藏 循环。`set-queue-placement` 的 `status` 表示状态栏中间（macOS 菜单栏下方居中，Windows 任务栏上方居中），`floating` 表示可拖动悬浮；状态栏模式不可拖动。`set-index` 控制圆球内序号的显示与隐藏；`set-task-title` 控制头顶任务标题的显示与隐藏（默认关闭）；`set-glass-opacity` 接受 0–1 的边框内色调透明度（Windows 为全屏低透明度色调、不做 DWM 模糊），颜色跟随当前红/绿边框；`set-blink` 控制黄/红/绿三种状态的呼吸式闪烁；桌面程序每次轮询会把当前设置（含 `sizePx`）作为查询参数带回，控制台据此回显。测试状态只替换返回给桌面程序/控制台的快照，不写 Session，不改变真实任务；`clear` 立即恢复真实状态。

插件的 Plugins 详情页通过 client 半部注册“唤醒灯配置”动作；新增 client 半部后需要重启 DSH 一次以加载客户端模块图。
