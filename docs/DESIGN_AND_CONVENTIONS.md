# 设计规范与代码约定

## 1. UI 与视觉一致性

- **Android 主端**：基于 Material Design 3 与 Compose，统一使用 `ui/theme/` 中的色彩、排版与 `Springs.kt` 物理弹性参数；卡片、弹窗与悬浮 Tab 栏（`LiquidGlassTabBar`）优先通过圆角与背景色层级区分，减少多余硬边框。
- **微信小程序家属端**：与 Android 端保持视觉与文案一致，遵循微信安全区与原生组件交互规范，避免引入额外 npm 构建步骤。
- **桌面小组件**：`RemoteViews` 布局需兼容主流国产 ROM，使用简单形状 drawable 与清晰的高对比文本。

## 2. 编码约定

- **Android / Kotlin**：
  - 领域逻辑尽量保持纯 Kotlin（无 `Context` 依赖），便于在 `app/src/test/` 下以 JUnit 快速验证。
  - 涉及外部配置（如云函数端点）必须通过 `BuildConfig` 读取，禁止在源码中硬编码真实域名、密钥或环境 ID。
  - 变更依赖版本时统一在 `gradle/libs.versions.toml` 维护。
- **微信小程序 / 云函数**：
  - 保持 CommonJS 模块风格，核心纯逻辑下沉至 `cloudfunctions/familySync/core.js` 与 `miniprogram/utils/`，确保 `node --test` 可直接运行而无需微信开发者工具或云端环境。
  - 错误提示区分「网络不可用」与「未绑定（`NOT_BOUND`）」，不得把网络失败静默当作解绑。

## 3. 安全与隐私清单

提交代码前请确认：
- `git status` 中不包含 `local.properties`、`project.config.json`、`project.private.config.json`、`cloudbaserc.json`、`config.local.js`、`.agents/`、`.archify/`、`.oil-ui/` 或任何签名文件。
- 测试用例仅使用虚拟占位数据（例如 `ABCD1234`、`https://example.tcloudbase.com/familySync`），不含真实地址、真实 `AppID`、环境 ID 或个人健康记录。
- 生产环境建议在云函数环境变量中配置 `SYNC_SECRET` 并在客户端保持一致。
