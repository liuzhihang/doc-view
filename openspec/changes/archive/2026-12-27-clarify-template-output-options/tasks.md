# Tasks

## 1. 输出选项与模板预览

- [x] 1.1 先复现应用后显示旧前缀，覆盖 Spring、Dubbo 及不应刷新场景，再修复预览失效。执行 `./gradlew test --tests '*TemplateConfigurationExperienceTest' --tests '*TemplateSettingsLifecycleTest'`。
- [x] 1.2 为分表、前缀、文件示例、控件布局、无障碍和重置补失败测试，再完善界面、中英文资源、用户指南和 CHANGELOG。执行 `./gradlew test --tests '*Template*Test' --tests '*ConfigurationExperienceTest' --tests '*BatchExport*Test' --tests '*PluginLocalizationTest'`。
- [x] 1.3 在原生搜索能找到设置页却看不到字段的复现基础上，补中英文定位和生命周期用例，接入 IDE 定位回调。运行 `./gradlew test --tests '*TemplateConfigurationExperienceTest' --tests '*ConfigurationExperienceTest' --tests '*TemplateSettingsLifecycleTest' --tests '*PluginLocalizationTest'`，在隔离 IDEA 检查搜索、草稿和预览。

## 2. 验收

- [x] 2.1 执行 `openspec validate --all --strict`、`git diff --check` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --offline --no-build-cache --no-configuration-cache --no-parallel`。核对测试 XML、实际构建包和 Verifier 结论。
- [x] 2.2 在隔离的 IDEA IU 263.7307.200 复核输出页布局、编辑与切换、应用后已有预览内容，记录原生覆盖范围和未测场景。
