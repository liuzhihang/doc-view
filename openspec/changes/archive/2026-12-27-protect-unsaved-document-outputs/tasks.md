# Tasks

## 1. 草稿保护与回归

- [x] 1.1 先复现未保存输出未被拒绝，验证真实 Document、目录别名和确认后冲突。运行 `./gradlew --offline test --tests '*UnsavedExportOutputTest' --tests '*ProjectDocumentReviewLifecycleTest'`。
- [x] 1.2 普通导出与项目发布共用检查，保留部分结果及冲突路径。运行 `./gradlew --offline test --tests '*UnsavedExportOutputTest' --tests '*BatchExportOverwriteTest' --tests '*ProjectDocumentReviewLifecycleTest' --tests '*ProjectDocumentExporterTest' --tests '*ProjectDocumentGenerationLifecycleTest' --tests '*PluginLocalizationTest'`。

## 2. 集成

- [x] 2.1 同步用户说明，在集成候选使用 `openspec validate protect-unsaved-document-outputs --strict`、`./gradlew --offline test` 和隔离 IDEA 核对普通导出、项目发布冲突信息及取消。
- [x] 2.2 复测原生窗口中已打开的索引和普通导出目标。用 `ProjectDocumentExportActionTest`、`UnsavedExportOutputTest` 核对已完成范围、缓存正文和草稿保护。
