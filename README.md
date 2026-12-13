# DSH 唤醒灯（插件 + KMP 桌面程序）

> 当前版本：DSH 唤醒灯 1.3.4 · 插件 0.3.2

给 DeepSeek Harness 配一盏独立的桌面唤醒灯：

- 每个任务一个悬浮圆灯：黄=执行中、红=需要介入、绿=完成，圆内序号默认关闭，**头顶任务标题也默认关闭**（可在控制台打开）；
- 多个任务对应多个圆灯，圆灯之间**无间隙、紧挨着**；可横向或竖直排列（托盘/菜单栏/右键切换）；
- **边框与悬浮队列是两个独立图层**：可只显示边框、只显示队列、同时显示，或都关闭；两个开关均可持久化；
- 需要人介入时：红圆灯 + 屏幕边缘红色脉冲框；完成时：绿圆灯 + 绿框，保留约 10 秒；边框内部有一层**低透明度毛玻璃/色调**，透明度可配置，颜色跟随边框（红/绿）；Windows 上不再使用 DWM 模糊，保证后方内容可读；
- 圆灯队列支持两种位置：**悬浮可拖动 / 状态栏中间**（macOS 顶部菜单栏下方居中，Windows 屏幕顶部居中）；
- 圆灯队列有两种显示模式：**一直显示（有任务即显示）/ 仅介入时显示**，并可随时用“悬浮队列”开关整体隐藏；圆灯默认 **10 px**，可**统一调整大小**（自定义 10–160 px，滑杆/数字输入；也保留小/中/大快捷切换）并持久化；支持**呼吸式闪烁**，黄/红/绿三种状态可分别开关；单个球体外部没有边框/阴影/光晕；队列整体增加灰色圆角外框，内部填充深灰色；圆角半径以 49 px 外框 12 px 为基准等比缩放；
- 悬浮层是独立 OS 窗口，不属于 DSH 页面，可跨 Space/全屏、置顶；边框点击穿透；
- 插件加载时检查、安装并启动唤醒灯程序；用户退出后空闲期不重开，下一次人介入时再启动一次。

## 目录

```text
plugin/                 DSH Host 插件（无构建、Node ESM）
desktop/shared/         KMP 共享状态/协议/轮询（KMP-ObservableViewModel + KMP-NativeCoroutines）
desktop/windowsApp/     Windows UI（Compose Desktop）
desktop/macosApp/       macOS UI（SwiftUI + AppKit，Swift Package 组装 .app，源码在 Sources/WakeLamp）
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
StateProjection ──► 127.0.0.1 HTTP bridge ──► KMP WakeLampController ──► WakeLampViewModel
        │                  ▲                        │
        │                  │ hello/state/goodbye    ▼
        ▼                  │                  WakeLampUiState
DesktopManager ── install/launch ──► 唤醒灯程序（macOS / Windows）
```

- 插件默认从 `~/.dsh/dsh-wakelamp/dist/manifest.json` 安装本地构建产物。
- 远程 HTTPS manifest + SHA-256 下载已实现，但默认关闭（`install.source: remote`）。
- 插件启动自身 HTTP 服务，写 `~/.dsh/dsh-wakelamp/bridge.json`（端口 + 每次启动轮换的 token）。
- 桌面程序用 `DSH_WAKELAMP_BRIDGE_FILE`、`DSH_HOME` 或默认路径发现桥。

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
./scripts/build.sh          # 产出 macosApp/build/DSH Wake Lamp.app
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

`publish-desktop-artifacts.sh` 把产物复制到 `~/.dsh/dsh-wakelamp/dist/` 并生成 manifest。

### 4. 安装插件

通过 DSH 的 Plugin Manager 安装 `plugin/` 目录，或：

```sh
dsh plugin add /absolute/path/to/plugin
```

安装后插件会尝试安装/启动唤醒灯程序。若唤醒灯程序已在运行，插件不会重复启动。

## 独立 UI 测试（不需要 DSH）

```sh
node plugin/tools/mock-bridge.js --port 47999 --bridge-file /tmp/dsh-wakelamp-mock/bridge.json
```

macOS 或 Windows 开发运行：

```sh
DSH_WAKELAMP_BRIDGE_FILE=/tmp/dsh-wakelamp-mock/bridge.json ./desktop/macosApp/scripts/run.sh
# 或（从 desktop 目录运行 JVM/Compose 版本）
cd desktop
DSH_WAKELAMP_BRIDGE_FILE=/tmp/dsh-wakelamp-mock/bridge.json GRADLE_USER_HOME=../.gradle-home ./gradlew :windowsApp:run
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
  localRoot: ''          # 默认 ~/.dsh/dsh-wakelamp/dist
  managedRoot: ''        # 默认 ~/.dsh/dsh-wakelamp/app
  executable: ''         # 开发模式：直接指定 .app/.exe，跳过安装
```

发现文件默认是 `$DSH_HOME/dsh-wakelamp/bridge.json`（未设置 `DSH_HOME` 时为 `~/.dsh/dsh-wakelamp/bridge.json`）；插件与桌面程序都支持用 `DSH_WAKELAMP_BRIDGE_FILE` 覆盖。

## 隐私

桥只监听回环地址，token 每次插件加载轮换；状态载荷包含任务 ID、session title（回退 cwd 目录名）、运行/介入/完成状态和完成剩余时间，不包含提示词、模型输出、工具参数或结果。发现文件在 POSIX 平台使用 `0600`；Windows 上 POSIX 模式位不生效，权限由用户目录 ACL 继承。

## Web 控制台

插件详情页（Plugins → 唤醒灯状态桥）提供“唤醒灯配置”按钮；点击后在当前窗口打开本机 Web 控制台（macOS DSH 的 `dsh-app://app` 会转发到 Host，浏览器则走同源 HTTP）。控制台顶部有“返回 DSH”：

- 状态：桥接端口、桌面客户端、任务/介入数、安装/启动状态、测试模式；
- 唤醒灯设置：横向/竖直排列，**统一自定义像素（10–160 px）**，**边框/悬浮队列独立开关**，**队列位置（悬浮/状态栏中间）**，**队列模式（一直/仅介入时）**，**边框毛玻璃透明度**，**显示/隐藏球内序号**，**显示/隐藏头顶标题**，分别开关黄/红/绿呼吸式闪烁；
- 测试：空闲、运行 1、运行 2、需要介入、完成、混合、清除测试；
- 设置通过 `/v1/state` 的命令队列下发，唤醒灯程序下一轮询应用并持久化；
- 测试状态只覆盖快照，不写 Session、不改变真实任务。

![Web 控制台](docs/screenshots/admin-console.png)

页面地址：`http://<dsh-web-host>/dsh-wakelamp/admin`；在 Desktop 中也可用 `dsh-app://app/dsh-wakelamp/admin`。管理 API 需要页面内嵌的每次进程随机 token（`X-DSH-Wakelamp-Admin`），只在本机 DSH Web 服务中提供。

> client 半部由 DSH 客户端模块图加载。若按钮仍是旧行为或点击无反应，先刷新 DSH 页面；仍未更新则重启 DSH 一次。控制台页面与 API 也可通过上面的 URL 直接访问。

## 视觉确认

| 功能示例：横向（标题/序号开，黄+红） | 功能示例：竖直（标题/序号开） | 功能示例：大号 140 px |
|---|---|---|
| ![横向中号](docs/screenshots/stack-horizontal.png) | ![竖直中号](docs/screenshots/stack-vertical.png) | ![横向大号](docs/screenshots/stack-large.png) |

| 功能示例：序号开（标题关） | 功能示例：序号关（标题关） |
|---|---|
| ![序号开](docs/screenshots/ball-text-on.png) | ![序号关](docs/screenshots/ball-text-off.png) |

| 作者 macOS 当前配置：10 px、仅球体、状态栏中间（顶部裁剪） |
|---|
| ![状态栏中间](docs/screenshots/statusbar-center.png) |

| 功能示例：红色毛玻璃（队列隐藏） | 功能示例：绿色毛玻璃（队列隐藏，鼠标移动后消失） |
|---|---|
| ![红色毛玻璃](docs/screenshots/glass-attention.png) | ![绿色毛玻璃](docs/screenshots/glass-green.png) |

| 红色边缘特写 | 绿色边缘特写 |
|---|---|
| ![红边](docs/screenshots/attention-corner.png) | ![绿边](docs/screenshots/completion-corner.png) |

> 以下横/竖、标题、序号和大号截图是功能示例，不是当前配置；作者 macOS 上的当前配置是 10 px、标题/序号关闭、仅球体、状态栏中间；代码默认仍为右下角悬浮。
>
> 每个圆灯对应一个任务：黄=执行中、红=需要介入、绿=完成。开启标题时显示该任务的 session title（没有标题时用项目目录名）；球内序号和头顶标题均可通过控制台独立开关，默认都关闭，只保留球体；边框内部为低透明度色调，透明度可在控制台调整；Windows 上不再模糊/遮挡后方内容；悬浮队列可设置为一直显示或仅需要介入时显示，并可用独立开关整体关闭；边框图层可单独开关，二者可任意组合；圆灯队列整体带灰色圆角外框，内部填充深灰色；圆角半径按 49 px 时 12 px 的比例随尺寸等比缩放；多个圆灯之间没有间距，紧紧相挨；可横向或竖直排列，并可在控制台用滑杆/数字输入统一自定义尺寸（10–160，界面文案写作 px；Windows 实际单位是 dp、macOS 是 pt，持久化），或用“圆灯大小”菜单快速切换小/中/大。标题为深色胶囊 + 白字，圆内为 Material 3 风格的 3D 渐变，黄灯用深色序号、红灯/绿灯用白色序号。闪烁为**呼吸式**：透明度在 1.0 与 0.55 之间用 1.6s ease-in-out 往返；黄/红/绿可分别开关，红色默认开启，设置持久化。
>
> 本页效果图均使用 macOS 新构建的 `DSH Wake Lamp.app` 和独立 mock 状态拍摄，不包含真实会话内容、个人书签或历史会话标题。

## 验证状态

- 插件单测：`38 passed`（projection / server / install / launch-manager / config / client / test-state；Windows 与 macOS 均可运行）。
- KMP shared JVM 测试：`28 passed`（本次 Windows 环境已运行：Protocol 4 + Controller 16 + UiState 8）。
- Windows Compose UI：`:windowsApp:compileKotlin` 与 `:windowsApp:createDistributable` 通过；1.3.4 已本地打包、发布，并由插件安装/启动，真实客户端连接成功（`appVersion=1.3.4`）；置顶/点击穿透/托盘/状态栏位置的实际交互仍需人工确认。
- Windows 边框：1.3.4 修复了边框窗口被 DPI 双重换算的问题（此前 1281×721 只覆盖 1920×1080 屏幕左上角）和顶层 Frame 未设置 `WS_EX_TRANSPARENT` 的问题；DPI-aware 实测 Frame 为 `0,0 1921×1081`、exstyle `0x80800A8`（含 `0x20`），子 Canvas 也带 `0x20`。1920×1080 截图逐像素确认红边在 `x=0/1919`、`y=0/1079`；A/B 命中测试确认带 `0x20` 时鼠标落到下层窗口、移除后落回覆盖层。
- 边框内部：1.3.4 移除 DWM 模糊与全屏高透明度着色，改为全屏低透明度色调（`glassOpacity` 控制，最大 8% 颜色），后方内容清晰可读；当前验证设置为 `0.8`（约 6.4% 色调），红色/绿色随状态变化。
- 队列位置：Windows 的“状态栏中间”为**屏幕顶部居中**；实测 30×30 队列窗口 `rect=945,12`，中心 X=960（1920 宽屏幕），不再位于底部。
- macOS：1.2.0 的 Kotlin/Native framework、Swift `.app` 构建成功；边框/悬浮队列的 4 种组合（仅边框/仅队列/同时/都关闭）已由 shared 测试覆盖，并在 1.2.0 上通过命令回显逐项验证；1.3.4 的 macOS 构建未在本次 Windows 环境复验。边框层级 25、毛玻璃 24、圆灯队列 26（毛玻璃在普通窗口之上、队列之下）。
- 视觉确认：全部 11 张效果图已重新拍摄（1.1.0 配置）；作者 macOS 当前配置见 `docs/screenshots/statusbar-center.png`（10 px、仅球体、状态栏中间）；`stack-*.png` 为标题/序号/大号功能示例。
- Web 控制台：页面已用独立 harness 渲染并截图；本机审计 profile 的 `/dsh-wakelamp/admin` 在线返回 200；旧 `/dsh-pet-bridge/admin` 仅在旧插件仍安装时返回 200（本机未执行迁移），移除旧插件后返回 404；设置命令已在线验证。
- 插件 0.3.2 已通过 Plugin Manager 装入 `desktop` profile；本机已发布 `~/.dsh/dsh-wakelamp/dist`，桌面程序 1.3.4 已安装并在线（client `appVersion=1.3.4`，桥 47821）。
- 未在真实 DSH 中触发一次审批/提问（避免打扰）；该映射由 projection 单测、admin 测试场景和 mock 红框测试覆盖。

## 从旧名称迁移

旧名：**DSH 桌宠 / DSH Desktop Pet**，旧命名空间 `dsh-pet`。本次为全量重命名，旧数据与旧偏好不会自动迁移。

1. 退出旧的 `DSH Desktop Pet.app`（或在活动监视器中退出）：
   ```sh
   killall "DSH Desktop Pet"
   ```
2. 在 Plugin Manager 中移除旧插件，或从当前 profile 的依赖/bundles 中删除 `@local/dsh-pet-bridge`。
3. 可选删除旧数据目录（旧设置、旧发现文件会一并删除）：
   ```sh
   rm -rf ~/.dsh/dsh-pet
   ```
4. 重新构建并发布新产物：
   ```sh
   ./desktop/macosApp/scripts/package.sh
   ./scripts/publish-desktop-artifacts.sh
   ```
5. 安装新插件：
   ```sh
   dsh plugin add /absolute/path/to/dsh-kmp/plugin
   ```
6. 重启 DSH，加载新 Host 插件和 client 半部。旧窗口位置、旧偏好会重置为新默认值。

迁移完成后，新数据位于 `~/.dsh/dsh-wakelamp/`，新产物名为 `DSH Wake Lamp.tar.gz`，新 Web 控制台为 `/dsh-wakelamp/admin`。

## 已知限制

- macOS 仅 arm64；v1 只覆盖主显示器。
- 计时提问超时后红框清除（不追踪“continued”状态）。
- 失败/中止不显示绿色；v1 不显示失败颜色。
- 远程安装默认关闭；本地构建产物是默认来源。
- 唤醒灯程序需用户启动或由插件拉起；未做登录自启、自动更新、公证。
- Windows 的 Acrylic 毛玻璃已改为低透明度色调（无 DWM 模糊），后方内容可读；最终视觉效果需在 Windows 真机确认。
