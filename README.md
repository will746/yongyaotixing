# 用药提醒（YongYaoTiXing）

面向长辈与家庭协同场景的 Android 用药提醒应用（Kotlin + Jetpack Compose + Material Design 3），配套 **微信小程序家属端** 与 **微信云开发 `familySync` 云函数**，实现药单配置下发、每日服药打卡回传、离线补传与多家庭管理。

> **隐私与安全说明**：本仓库不包含任何真实的微信 `AppID`、CloudBase `envId`、HTTP 网关地址、共享密钥或个人健康数据。所有部署配置均通过 `.gitignore` 忽略的本地文件注入，仓库内仅提供 `.example` 模板。

---

## 核心特性

- **Android 主端**
  - 按时段（早晨 / 中午 / 晚上 / 睡前等可自定义）管理服药清单、剂量、备注、暂停/停用与补服策略
  - 精确闹钟调度、开机恢复、全屏提醒页、悬浮窗提醒面板、提前提醒与 HyperOS 超级岛适配
  - 桌面小组件（`AppWidgetProvider`）展示当日服药进度与时段状态
  - 历史记录日历、连续不适提醒与本地 JSON 导出/导入备份
  - **家庭云同步**：默认按需同步，MD5 增量变化检测、断网日期离线补传、6 位 5 分钟动态绑定码与记录重置控制
- **微信小程序家属端（`wechat-miniprogram/miniprogram/`）**
  - 原生微信小程序（零 npm 构建），通过微信 `OPENID` 自动识别已绑定家庭
  - 支持查看今日用药、历史记录、新增/编辑药品与时段、多家庭切换与解绑
  - 通过 6 位动态绑定码加入家庭，无需重复输入
- **云函数后端（`wechat-miniprogram/cloudfunctions/familySync/`）**
  - 单云函数同时承接小程序 `wx.cloud.callFunction` 与 Android HTTP 网关 POST JSON
  - 事务级写入与方案版本号（`configVersion`）并发校验，可选 `SYNC_SECRET` 共享密钥保护

---

## 技术栈

| 模块 | 主要技术与版本 |
| --- | --- |
| Android 主端 | Kotlin `2.0.0`、AGP `8.5.2`、Jetpack Compose BOM `2024.09.00`、Material 3、Gson `2.11.0`、`minSdk 26` / `targetSdk 34` / `compileSdk 34`、Java `11` |
| 微信小程序 | 原生 WXML / WXSS / JS（基础库 `3.3.5`）、`pinyin-pro`（内置 vendor） |
| 云开发后端 | Node.js `20.19`、`wx-server-sdk` `~2.6.3`、CloudBase 文档数据库 |
| 测试框架 | JUnit `4.13.2`（Android 单元测试）、Node.js built-in `node:test`（云函数与小程序测试） |

---

## 目录结构

```text
.
├── app/                          # Android 应用模块
│   └── src/
│       ├── main/java/com/imm/yongyaotixing/
│       │   ├── alarm/            # 闹钟调度、悬浮窗、超级岛、通知分发
│       │   ├── data/             # 数据模型、本地存储、排序与日历逻辑
│       │   ├── sync/             # 家庭云同步引擎、MD5、HTTP 传输、后台任务
│       │   ├── ui/               # Jetpack Compose 页面、组件、主题与动效
│       │   └── widget/           # 桌面小组件
│       └── test/                 # JUnit 单元测试
├── wechat-miniprogram/
│   ├── cloudfunctions/familySync/# CloudBase 单云函数后端 + 单元测试
│   ├── miniprogram/              # 原生微信小程序家属端
│   ├── assets/                   # 小程序头像素材
│   ├── test/                     # 小程序启动、绑定、管理、渲染测试
│   └── README.md                 # 小程序部署与云开发说明
├── docs/                         # 架构、规范与版本管理文档
├── version.properties            # 全局唯一版本号来源
├── local.properties.example      # Android 本地配置模板
├── CHANGELOG.md                  # 变更日志
└── AGENTS.md                     # AI 协作开发速查指南
```

---

## 快速开始

### 1. Android 端本地配置与运行

```bash
cp local.properties.example local.properties
# 在 local.properties 中设置 sdk.dir，如需家庭云同步请填写 familySync.endpointUrl
# 也可以通过环境变量 FAMILY_SYNC_ENDPOINT 注入
```

构建与单元测试（建议使用 JDK 17）：

```bash
./gradlew testDebugUnitTest compileDebugKotlin
./gradlew assembleDebug
```

> 即使不填写 `familySync.endpointUrl`，Android 端也可正常编译与离线使用；仅家庭云同步请求会被安全跳过。

### 2. 微信小程序与云函数

```bash
cp wechat-miniprogram/project.config.example.json wechat-miniprogram/project.config.json
cp wechat-miniprogram/cloudbaserc.example.json wechat-miniprogram/cloudbaserc.json
cp wechat-miniprogram/miniprogram/config.local.example.js wechat-miniprogram/miniprogram/config.local.js
```

分别填入你自己的微信 `AppID` 与 CloudBase `envId`，详细部署步骤见 [wechat-miniprogram/README.md](wechat-miniprogram/README.md)。

运行云函数与小程序单元测试（无需安装额外依赖）：

```bash
node --test wechat-miniprogram/cloudfunctions/familySync/test/*.test.js wechat-miniprogram/test/*.test.js
```

---

## 文档导航

- [AGENTS.md](AGENTS.md) — AI 协作速查与变更约束
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — 整体架构、数据流与模块职责清单
- [docs/DESIGN_AND_CONVENTIONS.md](docs/DESIGN_AND_CONVENTIONS.md) — UI 视觉规范、代码约定与安全规则
- [docs/VERSIONING.md](docs/VERSIONING.md) — 单一版本源与发版流程
- [CHANGELOG.md](CHANGELOG.md) — 版本变更记录
- [wechat-miniprogram/README.md](wechat-miniprogram/README.md) — 微信云开发部署指南
