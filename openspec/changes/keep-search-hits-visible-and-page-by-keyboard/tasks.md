# Tasks

## 1. 实现与定向验证

- [x] 1.1 增加搜索行宽度、末行续页、焦点切换和空结果重置的失败用例，核对现有行为。运行 `./gradlew test --tests '*ProjectDocumentLibraryUiStateTest' --offline --no-build-cache` 并定位失败。
- [x] 1.2 调整结果显示和翻页、重置交互。重跑 `./gradlew test --tests '*ProjectDocumentLibraryUiStateTest' --offline --no-build-cache` 并确认通过。
- [x] 1.3 更新项目文档使用指南及 CHANGELOG，核对相对链接并运行 `git diff --check HEAD`。
- [x] 1.4 用 `ProjectDocumentLibraryUiStateTest` 与隔离 IDEA 验证搜索提示和操作按状态进入及退出辅助功能树，复测跨页和空结果重置。

## 2. 集成验收

- [x] 2.1 在隔离 IDEA 中核对长路径命中、跨页键盘、无结果清除和打开文档。在 verification.md 区分自动与原生覆盖。
- [x] 2.2 运行 `openspec validate --all --strict` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks`，核对测试和目标 IDE 的 Verifier 结果。
