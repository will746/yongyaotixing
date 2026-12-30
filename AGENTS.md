# AGENTS.md — YongYaoTiXing（用药提醒）

面向 AI 编码助手的快速定位与安全约束指南。改动前优先阅读本文件与 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)，避免全仓盲扫。

## 1. 项目概览

- **定位**：Android 用药提醒主端 + 微信小程序家属端 + CloudBase 单云函数后端（`familySync`）。
- **核心入口**：
  - Android 启动入口：`app/src/main/java/com/imm/yongyaotixing/MainActivity.kt`
  - Android 状态与业务中枢：`app/src/main/java/com/imm/yongyaotixing/ui/medication/MedicationViewModel.kt`
  - Android 同步引擎：`app/src/main/java/com/imm/yongyaotixing/sync/FamilySyncEngine.kt`
  - 微信小程序入口：`wechat-miniprogram/miniprogram/app.js`、`pages/bind/bind`
  - 云函数入口：`wechat-miniprogram/cloudfunctions/familySync/index.js`、`core.js`

## 2. 常用命令

```bash
# Android 单元测试 + Kotlin 编译（需 JDK 17）
./gradlew testDebugUnitTest compileDebugKotlin

# Android Debug APK 打包
./gradlew assembleDebug

# 微信小程序 + 云函数单元测试（Node 20+）
node --test wechat-miniprogram/cloudfunctions/familySync/test/*.test.js wechat-miniprogram/test/*.test.js
```

## 3. 配置与隐私红线

- **绝不提交**以下文件（已写入 `.gitignore`）：
  - `local.properties`（含 `sdk.dir` 和 `familySync.endpointUrl`）
  - `wechat-miniprogram/project.config.json`（含微信 `AppID`）
  - `wechat-miniprogram/project.private.config.json`
  - `wechat-miniprogram/cloudbaserc.json`（含 CloudBase `envId`）
  - `wechat-miniprogram/miniprogram/config.local.js`（含 CloudBase `envId`）
  - `*.jks`、`*.keystore`、`*.p12`、`*.pem`、`*.key`、`.env*`
- **模板同步**：新增本地配置项时，必须同步更新对应的 `.example` 文件。
- **Android 注入方式**：`app/build.gradle.kts` 从 `local.properties` 的 `familySync.endpointUrl` 或环境变量 `FAMILY_SYNC_ENDPOINT` 生成 `BuildConfig.FAMILY_SYNC_ENDPOINT`，缺省为空字符串，离线场景下不阻断编译与运行。
- **小程序注入方式**：`miniprogram/app.js` 通过 `try { require('./config.local'); }` 读取 `envId`，缺失时回退为空字符串。

## 4. 版本与文档规则

- 版本号唯一来源为根目录 [version.properties](version.properties)（`VERSION_NAME`、`VERSION_CODE`），不要在 `app/build.gradle.kts` 里硬编码。
- 变更发版流程见 [docs/VERSIONING.md](docs/VERSIONING.md)，设计约定见 [docs/DESIGN_AND_CONVENTIONS.md](docs/DESIGN_AND_CONVENTIONS.md)。

## 5. 关键业务不变量

1. **云端同步协议**：修改 `AppSyncRequest` / `AppSyncResponse` / `CreatePairCode*` 字段时，必须同步更新 `FamilySyncModels.kt`、`FamilySyncEngine.kt`、`cloudfunctions/familySync/core.js` 及两端单元测试。
2. **临时暂停 vs 长期停用**：当天暂停只记录 `pausedOnDateIso` / `todayPausedIds`，不得篡改长期方案中的 `enabled`。
3. **离线补传**：`previousDays` 仅用于补传断网日记录，绝不能覆盖当天的药单配置。
4. **绑定安全**：小程序通过云函数上下文 `OPENID` 鉴权，禁止跳过绑定校验或把查询失败误判为未绑定。
5. **版本并发控制**：小程序编辑保存必须携带打开页面时的 `configVersion`，冲突时提示重新加载。
