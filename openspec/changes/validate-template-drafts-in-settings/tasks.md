## 1. 模板设置

- [x] 1.1 先补失败回归，执行 `./gradlew test --tests '*TemplateSettingsLifecycleTest' --tests '*TemplateConfigurationExperienceTest' --tests '*CompactSettingsActionsTest' --offline --no-build-cache --no-configuration-cache --no-parallel` 记录旧实现行为。
- [x] 1.2 实现后台语法检查、错误定位、两种恢复与中英文消息，重跑 `./gradlew test --tests '*Template*Test' --tests '*CompactSettingsActionsTest' --offline --no-build-cache --no-configuration-cache --no-parallel` 验证。
- [x] 1.3 更新设置指南和验证记录，执行 `openspec validate validate-template-drafts-in-settings --strict` 与 `git diff --check HEAD`。

## 2. 集成

- [x] 2.1 在隔离 IDEA 验证预览定位、Apply/OK 失败保留草稿、取消与两种恢复，核对焦点及中英文显示。
- [x] 2.2 集成后执行 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks` 并核对结果。
