# 唤醒灯状态桥

这是一个只读的 DeepSeek Harness Host 插件，并带有一个轻量 client 半部提供配置入口。它把当前 DSH 会话的活动压缩成很小的状态，通过本机回环 HTTP 提供给独立的桌面唤醒灯程序，并在唤醒灯缺失时安装、启动它。

## 功能

- 任务列表：每个根会话 turn 一项，带 session title（回退 cwd 目录名）；介入时对应项变红；完成项保留 10 秒。
- 需要人介入：审批、`ask_user_question`、计划审阅等。
- 任务完成：最近一次成功的根 turn，默认保留 10 秒供绿灯提示。
- 双向通道：桌面程序登记、心跳、退出通知、命令确认；插件返回状态与诊断。
- 安装与启动：默认使用本地构建产物；也可配置 HTTPS manifest 远程下载（默认关闭）。
- 用户退出桌面程序后，本次 DSH 运行期间不会自动重开；下一次出现人介入状态时再启动一次。

## 使用

1. 在插件目录执行 `node --test test/*.test.js`，然后构建桌面程序并把产物发布到 `~/.dsh/dsh-wakelamp/dist/`。
2. 通过 Plugin Manager 或 `dsh plugin add <目录>` 安装本插件。
3. 插件加载后会启动 `127.0.0.1:47821` 的桥，并尝试安装/启动唤醒灯。
4. 桌面程序读取 `~/.dsh/dsh-wakelamp/bridge.json` 连接。

## 配置

见 `cordis.patch.yml`。默认 `install.source=local`，从 `~/.dsh/dsh-wakelamp/dist/manifest.json` 安装。开发时可用 `install.executable` 直接指定可执行文件/`.app`。

远程模式：

```yaml
install:
  source: remote
  manifestUrl: https://example.com/dsh-wakelamp/manifest.json
```

只接受 HTTPS；安装包必须提供 SHA-256。

## 隐私

桥只监听 `127.0.0.1`，使用每次插件加载生成的 token 鉴权；载荷包含任务 ID、session title（回退 cwd 目录名）、状态和完成剩余时间，不包含提示词、模型输出、工具参数或结果。发现文件在 POSIX 平台权限为 `0600`；Windows 上由用户目录 ACL 控制。

## Web 控制台

插件的 Plugins 详情页提供一个“唤醒灯配置”按钮，打开 `/dsh-wakelamp/admin`：

- 查看桥接、客户端、任务、安装/启动和测试模式；
- 设置排列方向、自定义 10–160 px 统一尺寸、边框与悬浮队列独立显隐、队列位置与显示模式、边框毛玻璃透明度、球内序号与头顶标题显隐、黄/红/绿呼吸式闪烁；
- 注入空闲、运行、介入、完成、混合测试状态并清除。

设置通过桌面程序轮询的命令队列下发；测试状态只覆盖快照，不写 Session。管理页面和 API 仅由本机 DSH Web 服务提供，写操作需要页面内嵌的每进程 token。

## 诊断

`GET /v1/health`（带 token）返回插件 pid、安装状态、启动状态和在线桌面客户端。`GET /v1/state` 是桌面程序轮询的状态快照。
