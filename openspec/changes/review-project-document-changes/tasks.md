# Tasks

## 1. 项目文档核对与更新

- [x] 1.1 先用真实索引和页面验证新增、修改、移出、仅来源变化、自定义模板与只读性，再实现对照。运行 `./gradlew --offline test --tests '*ProjectDocumentReviewTest' --tests '*ProjectDocumentIndexServiceTest' --tests '*ProjectDocumentExporterTest'`。
- [x] 1.2 复用 PSI 扫描，覆盖未保存编辑、首次生成、损坏文档、输出冲突、取消与过期。运行 `./gradlew --offline test --tests '*ProjectDocumentReviewLifecycleTest' --tests '*ProjectDocumentGenerationLifecycleTest'`。
- [x] 1.3 明确确认后只更新核对过的整批输入和基线，保留直接更新和部分发布保护。更新架构说明。运行 `./gradlew --offline test --tests '*ProjectDocumentReview*Test' --tests '*ProjectDocumentPartialLibraryUiTest' --tests '*ProjectDocumentExporterTest'`。

## 2. 变更清单和差异

- [x] 2.1 为导出菜单、中文和英文查找入口及图标增加回归检查。实现显式触发、进度与失败恢复，运行 `./gradlew --offline test --tests '*PluginIconContractTest' --tests '*PluginLocalizationTest' --tests '*ProjectDocumentExportActionTest'`。
- [x] 2.2 先验证类别、关键词、空结果与选择，再实现键盘浏览、只读差异、确认和关闭。运行 `./gradlew --offline test --tests '*ProjectDocumentReviewDialogTest' --tests '*ProjectSearchComparisonMenuTest'`。
- [x] 2.3 同步中英文产品说明、指南、更新日志和路线图，核对链接、消息键与实际入口并运行 `git diff --check HEAD`。

## 3. 集成验证

- [x] 3.1 在隔离 IU 263.7307.200 的虚构项目核对菜单、清单筛选、只读差异、关闭不写入和显式更新，记录中英文、主题、文件前后及未验边界。
- [x] 3.2 运行 `./gradlew --offline --no-configuration-cache --no-parallel --no-build-cache --rerun-tasks test verifyPluginProjectConfiguration buildPlugin verifyPlugin` 与 `OPENSPEC_TELEMETRY=0 openspec validate --all --strict`，回读测试数、开发包、兼容性及 Git 范围。
