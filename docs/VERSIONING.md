# 版本管理与发版流程

本项目遵循 [Semantic Versioning 2.0.0](https://semver.org/spec/v2.0.0.html)（`MAJOR.MINOR.PATCH`）。

## 1. 单一版本源

根目录 [version.properties](../version.properties) 是 Android 应用版本号的唯一来源：

```properties
VERSION_NAME=1.0.0
VERSION_CODE=1
```

[app/build.gradle.kts](../app/build.gradle.kts) 在构建时自动读取这两个字段并写入 `defaultConfig.versionName` 与 `defaultConfig.versionCode`。禁止在 Gradle 脚本中硬编码版本号。

## 2. 版本号递增规则

- **PATCH（`1.0.x`）**：Bug 修复、UI 细节微调、文档或测试补充，不破坏同步协议。
- **MINOR（`1.x.0`）**：向下兼容的新功能、新页面或可选配置项。
- **MAJOR（`x.0.0`）**：不兼容的同步协议变更（需配套升级 Android、小程序与云函数）或数据结构重构。
- 每次正式发版时，`VERSION_CODE` 必须严格单调递增（`+1`）。

## 3. 标准发版步骤

1. 更新 `version.properties` 中的 `VERSION_NAME` 与 `VERSION_CODE`。
2. 在 [CHANGELOG.md](../CHANGELOG.md) 中将 `[Unreleased]` 内容移至新版本标题下，注明发布日期。
3. 运行全量校验：
   ```bash
   ./gradlew testDebugUnitTest compileDebugKotlin
   node --test wechat-miniprogram/cloudfunctions/familySync/test/*.test.js wechat-miniprogram/test/*.test.js
   ```
4. 若涉及云函数协议变更，同步部署 CloudBase `familySync` 云函数并上传微信小程序体验版。
5. 提交变更并打 annotated tag：
   ```bash
   git commit -m "chore(release): vX.Y.Z"
   git tag -a vX.Y.Z -m "Release vX.Y.Z"
   git push origin main --follow-tags
   ```
