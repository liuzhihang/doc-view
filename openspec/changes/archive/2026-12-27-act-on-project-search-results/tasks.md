# Tasks

## 1. 行操作

- [x] 1.1 用 PSI 夹具验证方法身份与失效场景，运行 `./gradlew test --offline --tests '*ProjectSearchSourceTest'`。
- [x] 1.2 为结果提供原生菜单、键盘入口、复制、定位、草稿、模块筛选与显式更新，运行 `./gradlew test --offline --tests '*ProjectDocumentLibraryUiStateTest'`。

## 2. 验收

- [x] 2.1 同步中英文资源和指南，运行 `openspec validate act-on-project-search-results --strict`、`git diff --check` 并核对链接。
- [x] 2.2 运行 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --rerun-tasks`，在隔离 IDEA 核对鼠标、键盘、剪贴板、源码、HTTP 草稿和快照更新。

## 3. 异步动作回归

- [x] 3.1 覆盖连续改选、提交至状态刷新间隔、独立目录操作、同快照分页与 IDE 取消，运行 `./gradlew test --offline --tests '*ProjectDocumentLibraryUiStateTest' --tests '*FileEditorOpenSupportTest' --tests '*ProjectSearchSourceTest'`。

## 4. 冲突引导

- [x] 4.1 复测手动修改、复制拒绝、冲突保护和恢复原文后的重新打开。执行 `./gradlew test --offline --tests '*PluginLocalizationTest' --tests '*ProjectDocumentLibraryUiStateTest' --tests '*ProjectDocumentPartialLibraryUiTest'` 验证两种语言的提示和原有文件保护。
- [x] 4.2 在面板夹具和原生界面检查完整性错误只提示一次，悬浮和辅助功能文本仍有总数。运行 `./gradlew test --offline --tests '*ProjectDocumentLibraryUiStateTest'`。
