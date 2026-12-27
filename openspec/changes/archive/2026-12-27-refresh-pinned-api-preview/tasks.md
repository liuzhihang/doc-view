# Tasks

## 1. 预览刷新

- [x] 1.1 在 PreviewLifecycleTest 先复现缺少刷新，再实现未保存编辑、类及单方法、重载定位、缺失保护与阅读位置。用 `./gradlew test --tests '*PreviewLifecycleTest'` 核对。
- [x] 1.2 完成中英文入口、索引和取消恢复、旧输出及回调保护。用 `./gradlew test --tests '*PreviewLifecycleTest' --tests '*PluginLocalizationTest' --tests '*PreviewWorkflowTest'` 验证。
- [x] 1.3 同步用户指南及 CHANGELOG，核对中英文操作并执行 `openspec validate refresh-pinned-api-preview --strict`。
- [x] 1.4 修复全量检查中复现的嵌套字段取消后反复重新生成。用 `GenerationCancellationPublicationTest` 与 `PreviewLifecycleTest` 核对整类与嵌套解析取消、未保存编辑、代次及手动重试。

## 2. 集成验证

- [x] 2.1 使用隔离 IDEA 核验类与单方法刷新、窄窗口、键盘、深浅主题、固定返回源码、滚动位置和 HTML 模式。
- [x] 2.2 执行 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin`，核对全量报告与兼容性。
