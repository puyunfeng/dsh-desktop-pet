# dsh-wakelamp-bridge

DeepSeek Harness Host 插件（附带轻量 client 半部提供配置入口）：把会话活动压缩成本机状态，供独立桌面唤醒灯程序轮询；可在唤醒灯缺失时安装并启动它。

## 功能

- 每个任务一个条目：根会话 running、任意会话 attention、根会话 completed（保留 hold 窗口）；每项带 session title（回退 cwd 目录名）；
- 需要人介入：审批、`ask_user_question`、计划审阅等；
- 最近一次成功完成（默认 10s 绿灯窗口）；
- 双向通道：桌面程序 `hello` / 状态轮询（兼心跳）/ `goodbye` / 命令确认；插件返回状态与设置命令（布局、尺寸、显隐、队列、闪烁、标题、重连等）。
- 安装与启动：
  - 默认从 `~/.dsh/dsh-wakelamp/dist/manifest.json` 安装本地构建产物；
  - 可选 HTTPS manifest + SHA-256 远程下载（默认关闭）；
  - 启动后若用户主动退出，空闲期不重开，下一次 attention 再启动一次；
- 只读 DSH 事件，不修改 Session 日志。

## 安装

在 Plugin Manager 中添加本目录，或：

```sh
dsh plugin add /absolute/path/to/plugin
```

插件加载后会启动 `127.0.0.1` 桥并写 `~/.dsh/dsh-wakelamp/bridge.json`。

## 配置

见 `cordis.patch.yml`。关键项：

| 配置 | 默认 | 说明 |
|---|---|---|
| `port` | `47821` | 被占用时自动递增最多 20 次 |
| `completionHoldMs` | `10000` | 绿灯窗口 |
| `launch.onLoad` | `true` | 插件加载即检查/安装/启动 |
| `launch.relaunchOnNextAttention` | `true` | 用户退出后，下一次介入再拉起 |
| `install.source` | `local` | `local` / `remote` |
| `install.manifestUrl` | `''` | remote 时的 HTTPS manifest |
| `install.executable` | `''` | 直接指定 .app/.exe，跳过安装 |

## 测试

```sh
node --test test/*.test.js
```

无需 DSH。测试覆盖：

- `projection.test.js`：事件投影、双来源去重、bootstrap、完成窗口；
- `server.test.js`：鉴权、hello/state/goodbye/ack、health、发现文件；
- `install.test.js`：本地/远程安装、SHA-256、安全 tar、原子安装；
- `launch-manager.test.js`：启动冷却、单实例协调、用户退出后抑制与再次介入拉起；
- `config.test.js`：新命名空间下的默认路径；
- `test-state.test.js` / `client.test.js`：测试场景快照与详情页配置按钮。

## Web 控制台

插件详情页提供“唤醒灯配置”按钮，打开 `/dsh-wakelamp/admin`（由 DSH Web 服务提供）：

- 查看桥接/客户端/任务/安装/启动状态；
- 设置横向/竖直排列、自定义 10–160 px 统一尺寸、边框/悬浮队列独立开关、队列位置（悬浮/状态栏中间）、队列模式（一直/仅介入时）、边框毛玻璃透明度、球内序号与头顶标题显隐、黄/红/绿呼吸式闪烁；
- 注入空闲/运行 1/运行 2/需要介入/完成/混合测试状态，或清除测试。

设置通过 `/v1/state` 的命令队列发送给桌面程序；测试只覆盖快照，不写 Session。管理 API 使用页面内嵌的每进程 token。

> 新增 client 半部后需要重启 DSH 一次以加载客户端模块图；控制台页面和 API 在此之前已可直接访问。

## 独立 UI mock

```sh
node tools/mock-bridge.js --port 47999 --bridge-file /tmp/dsh-wakelamp-mock/bridge.json
```

## 隐私

桥只监听 `127.0.0.1`；token 每次插件加载轮换；载荷包含任务 ID、session title（回退 cwd 目录名）、状态和完成剩余时间，不包含提示词、模型输出、工具参数或结果；发现文件在 POSIX 平台为 `0600`，Windows 上由用户目录 ACL 控制。

## 协议

见仓库 `docs/protocol.md`。
