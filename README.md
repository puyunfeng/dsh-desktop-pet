# DSH 桌宠（插件 + KMP 桌面程序）

给 DeepSeek Harness 配一个独立的桌面状态层：

- 每个任务一个悬浮圆灯：黄=执行中、红=需要介入、绿=完成，圆内序号默认关闭，**头顶任务标题也默认关闭**（可在控制台打开）；
- 多个任务对应多个圆灯，圆灯之间**无间隙、紧挨着**；可横向或竖直排列（托盘/菜单栏/右键切换）；
- 需要人介入时：红圆灯 + 屏幕边缘红色脉冲框；完成时：绿圆灯 + 绿框，保留约 10 秒；边框内部有一层**毛玻璃**，透明度可配置，颜色跟随边框（红/绿）；
- 悬浮球队列支持两种位置：**悬浮可拖动 / 状态栏中间**（macOS 顶部菜单栏下方居中，Windows 任务栏上方居中）；
- 球队列有三种显示模式：**一直显示（有任务即显示）/ 仅介入时显示 / 隐藏**；圆灯默认 **10 px**，可**统一调整大小**（自定义 10–160 px，滑杆/数字输入；也保留小/中/大快捷切换）并持久化；支持**呼吸式闪烁**，黄/红/绿三种状态可分别开关；单个球体外部没有边框/阴影/光晕；队列整体增加灰色圆角外框，内部填充深灰色；圆角半径以 49 px 外框 12 px 为基准等比缩放；
- 悬浮层是独立 OS 窗口，不属于 DSH 页面，可跨 Space/全屏、置顶；边框点击穿透；
- 插件加载时检查、安装并启动桌面程序；用户退出后空闲期不重开，下一次人介入时再启动一次。

## 目录

```text
plugin/                 DSH Host 插件（无构建、Node ESM）
desktop/shared/         KMP 共享状态/协议/轮询（KMP-ObservableViewModel + KMP-NativeCoroutines）
desktop/windowsApp/     Windows UI（Compose Desktop）
desktop/macosApp/       macOS UI（SwiftUI + AppKit，Swift Package 组装 .app）
docs/PLAN.md            实现计划
docs/protocol.md        本机通信协议 v1
scripts/                发布本地安装产物
```

插件和桌面程序**互不 import**，只通过 `127.0.0.1` HTTP 协议通信；测试可分别进行。

## 架构

```text
DSH session/agent events
        │ 只读
        ▼
StateProjection ──► 127.0.0.1 HTTP bridge ──► KMP PetController ──► PetViewModel
        │                  ▲                        │
        │                  │ hello/state/goodbye    ▼
        ▼                  │                  PetUiState
DesktopManager ── install/launch ──► 桌面程序（macOS / Windows）
```

- 插件默认从 `~/.dsh/dsh-pet/dist/manifest.json` 安装本地构建产物。
- 远程 HTTPS manifest + SHA-256 下载已实现，但默认关闭（`install.source: remote`）。
- 插件启动自身 HTTP 服务，写 `~/.dsh/dsh-pet/bridge.json`（端口 + 每次启动轮换的 token）。
- 桌面程序用 `DSH_PET_BRIDGE_FILE`、`DSH_HOME` 或默认路径发现桥。

## 快速开始

### 1. 测试插件（不需要 DSH）

```sh
cd plugin
node --test test/*.test.js
```

### 2. 构建桌面程序

macOS：

```sh
cd desktop/macosApp
./scripts/build.sh          # 产出 macosApp/build/DSH Desktop Pet.app
./scripts/run.sh
```

Windows：

```powershell
cd desktop
.\gradlew.bat :windowsApp:run
```

Windows 安装包/可分发目录：

```powershell
.\desktop\windowsApp\scripts\package-windows.ps1
```

### 3. 发布本地安装产物给插件

```sh
# macOS（当前机器）
./desktop/macosApp/scripts/package.sh
./scripts/publish-desktop-artifacts.sh
```

`publish-desktop-artifacts.sh` 把产物复制到 `~/.dsh/dsh-pet/dist/` 并生成 manifest。

### 4. 安装插件

通过 DSH 的 Plugin Manager 安装 `plugin/` 目录，或：

```sh
dsh plugin add /absolute/path/to/plugin
```

安装后插件会尝试安装/启动桌面程序。若桌面程序已在运行，插件不会重复启动。

## 独立 UI 测试（不需要 DSH）

```sh
node plugin/tools/mock-bridge.js --port 47999 --bridge-file /tmp/dsh-pet-mock/bridge.json
```

macOS 或 Windows 开发运行：

```sh
DSH_PET_BRIDGE_FILE=/tmp/dsh-pet-mock/bridge.json ./desktop/macosApp/scripts/run.sh
# 或（从 desktop 目录运行 JVM/Compose 版本）
cd desktop
DSH_PET_BRIDGE_FILE=/tmp/dsh-pet-mock/bridge.json GRADLE_USER_HOME=../.gradle-home ./gradlew :windowsApp:run
```

mock 每 26 秒循环：运行 → 介入（红）→ 运行 → 完成（绿 10s）→ 空闲。

## 配置

插件配置在 `plugin/cordis.patch.yml`：

```yaml
launch:
  onLoad: true
  relaunchOnNextAttention: true
  cooldownMs: 60000
  maxAttemptsPerHour: 10
install:
  source: local          # local | remote
  manifestUrl: ''        # remote 时填 HTTPS manifest
  localRoot: ''          # 默认 ~/.dsh/dsh-pet/dist
  managedRoot: ''        # 默认 ~/.dsh/dsh-pet/app
  executable: ''         # 开发模式：直接指定 .app/.exe，跳过安装
```

## 隐私

桥只监听回环地址，token 每次插件进程启动轮换；状态载荷包含任务 ID、session title（回退 cwd 目录名）、运行/介入/完成状态和完成剩余时间，不包含提示词、模型输出、工具参数或结果。发现文件权限 `0600`。

## Web 控制台

插件详情页（Plugins → 桌宠状态桥）提供“桌宠配置”按钮；点击后在当前窗口打开本机 Web 控制台（macOS DSH 的 `dsh-app://app` 会转发到 Host，浏览器则走同源 HTTP）。控制台顶部有“返回 DSH”：

- 状态：桥接端口、桌面客户端、任务/介入数、安装/启动状态、测试模式；
- 桌面设置：横向/竖直排列，**统一自定义像素（10–160 px）**，**队列位置（悬浮/状态栏中间）**，**队列显示（一直/仅介入时/隐藏）**，切换边框，**边框毛玻璃透明度**，**显示/隐藏球内序号**，**显示/隐藏头顶标题**，分别开关黄/红/绿呼吸式闪烁；
- 测试：空闲、运行 1、运行 2、需要介入、完成、混合、清除测试；
- 设置通过 `/v1/state` 的命令队列下发，桌面程序下一轮询应用并持久化；
- 测试状态只覆盖快照，不写 Session、不改变真实任务。

![Web 控制台](docs/screenshots/admin-console.png)

页面地址：`http://<dsh-web-host>/dsh-pet-bridge/admin`；在 Desktop 中也可用 `dsh-app://app/dsh-pet-bridge/admin`。管理 API 需要页面内嵌的每次进程随机 token（`X-DSH-Pet-Admin`），只在本机 DSH Web 服务中提供。

> client 半部由 DSH 客户端模块图加载。若按钮仍是旧行为或点击无反应，先刷新 DSH 页面；仍未更新则重启 DSH 一次。控制台页面与 API 也可通过上面的 URL 直接访问。

## 视觉确认

| 功能示例：横向（标题开） | 功能示例：竖直（标题开） | 功能示例：大号 |
|---|---|---|
| ![横向中号](docs/screenshots/stack-horizontal.png) | ![竖直中号](docs/screenshots/stack-vertical.png) | ![横向大号](docs/screenshots/stack-large.png) |

| 功能示例：序号开 | 功能示例：序号关 |
|---|---|
| ![序号开](docs/screenshots/ball-text-on.png) | ![序号关](docs/screenshots/ball-text-off.png) |

| 当前默认：10 px、仅球体、状态栏中间 |
|---|
| ![状态栏中间](docs/screenshots/statusbar-center.png) |

| 功能示例：红色毛玻璃 | 功能示例：绿色毛玻璃（鼠标移动后消失） |
|---|---|
| ![红色毛玻璃](docs/screenshots/glass-attention.png) | ![绿色毛玻璃](docs/screenshots/glass-green.png) |

| 红色边缘特写 | 绿色边缘特写 |
|---|---|
| ![红边](docs/screenshots/attention-corner.png) | ![绿边](docs/screenshots/completion-corner.png) |

> 以下横/竖、标题、序号和大号截图是功能示例，不是当前默认；当前默认是 10 px、标题/序号关闭、仅球体。
>
> 每个圆灯对应一个任务：黄=执行中、红=需要介入、绿=完成。开启标题时显示该任务的 session title（没有标题时用项目目录名）；球内序号和头顶标题均可通过控制台独立开关，默认都关闭，只保留球体；边框内部为带颜色的毛玻璃层，透明度可在控制台调整；队列可设置为一直显示、仅需要介入时显示或隐藏；球队列整体带灰色圆角外框，内部填充深灰色；圆角半径按 49 px 时 12 px 的比例随尺寸等比缩放；多个圆灯之间没有间距，紧紧相挨；可横向或竖直排列，并可在控制台用滑杆/数字输入统一自定义像素（10–160 px，持久化），或用“圆灯大小”菜单快速切换小/中/大。标题为深色胶囊 + 白字，圆内为 Material 3 风格的 3D 渐变，黄灯用深色序号、红灯/绿灯用白色序号。闪烁为**呼吸式**：透明度在 1.0 与 0.55 之间用 1.6s ease-in-out 往返；黄/红/绿可分别开关，红色默认开启，设置持久化。

## 验证状态

- 插件单测：`34 passed`（projection / server / install / launch-manager）。
- KMP shared JVM 测试：`23 passed`（协议、状态归约、轮询、重连、命令、偏好）。
- Windows Compose UI：已编译；已在 macOS 上用 mock 验证进程存活、连接、hello、状态轮询。Windows 真机的置顶/点击穿透/托盘行为仍需在 Windows 上确认。
- macOS：Kotlin/Native framework、Swift `.app` 均构建成功；已在 mock 与真实插件下运行。通过原生窗口查询验证了边框、毛玻璃和球队列的显隐；边框层级 25、毛玻璃 24、球队列 26（毛玻璃在普通窗口之上、队列之下）。
- 视觉确认：当前默认见 `docs/screenshots/statusbar-center.png`（10 px、仅球体、状态栏中间、灰色外框+深灰填充）；`stack-*.png` 为标题/序号/大号功能示例。
- Web 控制台：页面与 API 已在线验证；10 px 默认对应灰色外框 20×20，39 px 对应 49×49，80 px 对应 90×90；球内序号和头顶标题默认关闭，只保留球体；队列三种显示模式、悬浮/状态栏中间、自定义像素、毛玻璃透明度与黄/红/绿闪烁均已实测；绿色毛玻璃在鼠标移动时立即消失（红色保持）；灰色外框圆角按 12/49 比例缩放。

- 插件已安装到当前 `desktop` profile（link 安装），并已验证：
  - 自动从 `~/.dsh/dsh-pet/dist` 安装到 `~/.dsh/dsh-pet/app/1.0.0`；
  - 自动启动 macOS `.app`；
  - 桌面程序通过 `/v1/hello` 登记，`/v1/state` 返回 `runningCount=1`（本会话运行中）；
  - `/v1/health` 可见在线客户端。
- 未在真实 DSH 中触发一次审批/提问（避免打扰）；该映射由 projection 单测、admin 测试场景和 mock 红框测试覆盖。

## 已知限制

- macOS 仅 arm64；v1 只覆盖主显示器。
- 计时提问超时后红框清除（不追踪“continued”状态）。
- 失败/中止不显示绿色；v1 不显示失败颜色。
- 远程安装默认关闭；本地构建产物是默认来源。
- 桌面程序需用户启动或由插件拉起；未做登录自启、自动更新、公证。
- Windows 的 Acrylic 毛玻璃为 best-effort，最终视觉效果需在 Windows 真机确认。
