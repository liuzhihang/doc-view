# Tasks

## 1. 回归与修复

- [x] 1.1 在同一 EDT 事件里覆盖搜索、返回目录和刷新换根，先在原实现复现，再用 `./gradlew test --tests '*ApiTreeRefreshTest' --tests '*ProjectDocumentLibraryUiStateTest' --rerun-tasks` 验证修复。
- [x] 1.2 只在卡片或根数据切换后更新动作上下文，保留隐藏目录隔离和现有空目录保护，补充正式版更新日志。

## 2. 发布复验

- [x] 2.1 用 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --no-build-cache`、`openspec validate --all --strict` 和 `git diff --check` 核验候选。
- [x] 2.2 将正式 ZIP 装入隔离 IDEA，按搜索、对比、辅助功能返回、首次导出顺序复测，验证取消和写入结果。
