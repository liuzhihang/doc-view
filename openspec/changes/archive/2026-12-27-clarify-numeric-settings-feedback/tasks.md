# Tasks

## 1. 实现与定向验证

- [x] 1.1 为标题规范化、非法输入定位和 YApi 校验增加回归测试，确认旧代码的问题。运行 `./gradlew test --tests '*JavadocRulesSettingsTest' --tests '*IntegrationSettingsLifecycleTest' --offline --no-build-cache` 并定位失败。
- [x] 1.2 落实成功回填、可修正错误与双语提示，复核失败时保存值不变。重跑 `./gradlew test --tests '*JavadocRulesSettingsTest' --tests '*IntegrationSettingsLifecycleTest' --offline --no-build-cache` 并确认通过。
- [x] 1.3 更新设置和平台指南及 CHANGELOG，核对相对链接并运行 `git diff --check HEAD`。

## 2. 集成验收

- [x] 2.1 在隔离 IDEA 中核对合法标题回填和非法数字错误提示，使用空凭据且不上传。在 verification.md 区分自动与原生覆盖。
- [x] 2.2 运行 `openspec validate --all --strict` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks`，核对测试和目标 IDE 的 Verifier 结果。
