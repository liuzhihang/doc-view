# Tasks

## 1. 入口和搜索视图

- [x] 1.1 为状态行入口、目录上下文隔离和中英文提示补失败测试，完成实现并更新使用指南。运行 `./gradlew test --tests '*ProjectDocumentLibraryUi*Test' --tests '*DocViewActionLayoutTest' --tests '*PluginLocalizationTest'`。
- [x] 1.2 调整搜索结果的路由、签名和命中显示，验证上下键与选区，更新搜索说明。运行 `./gradlew test --tests '*ProjectDocumentLibraryUiStateTest'`。

## 2. 往返与快照

- [x] 2.1 验证 45 条索引分页往返、查询变化、换代、损坏和取消，再实现恢复和失效处理。更新用户指南和 CHANGELOG。运行 `./gradlew test --tests '*ProjectDocumentLibraryUiStateTest' --tests '*ProjectDocumentPartialLibraryUiTest' --tests '*DocViewToolWindowLifecycleTest'`。
- [x] 2.2 为方法及框架筛选补实际索引测试，核验组合条件、快速编辑、分页和 Esc。修正搜索指南，运行 `./gradlew test --tests '*ProjectDocumentLibraryUi*Test' --tests '*ProjectDocumentIndexServiceTest' --tests '*PluginLocalizationTest'`。
- [x] 2.3 在原生返回焦点和状态截断复现基础上，验证局部上键、窄窗摘要、打开提示和相同筛选不重查。运行 `./gradlew test --tests '*ProjectDocumentLibraryUi*Test' --tests '*ProjectDocumentPartialLibraryUiTest' --tests '*PluginLocalizationTest'`，并在原生界面核对上键后可直接编辑。
- [x] 2.4 补充索引损坏后修复、部分文件不可用、显式打开首页与自动刷新相遇时的回归。执行 `./gradlew test --tests '*ProjectDocumentLibraryUiStateTest' --tests '*ProjectDocumentPartialLibraryUiTest' --tests '*ProjectDocumentIndexServiceTest'`。

## 3. 联合验证

- [x] 3.1 运行 `openspec validate --all --strict`、`git diff --check` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --offline --no-build-cache --no-configuration-cache --no-parallel`，核验测试 XML、插件包和兼容性。
- [x] 3.2 在隔离 IDEA IU 263.7307.200 的虚构项目验证入口、窄侧栏、分页返回、键盘和真实 Markdown 打开，记录验证环境和边界。
