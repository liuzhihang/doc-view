# Tasks

## 1. 单接口对比

- [x] 1.1 先写失败用例，再复用页面包装和当前方法生成逻辑，验证未保存编辑、模板、重载、错页及不可生成的方法。运行 `./gradlew test --tests '*ProjectSearchComparisonTest'`。
- [x] 1.2 加入菜单、只读 Diff、内联反馈与请求失效保护。运行 `./gradlew test --tests '*ProjectSearchComparisonTest' --tests '*ProjectSearchComparisonMenuTest' --tests '*ProjectSearchSourceTest' --tests '*ProjectDocumentLibraryUiStateTest' --tests '*ProjectDocumentExporterTest'` 验证行操作与导出回归。
- [x] 1.3 整合中英文消息、用户文档及 CHANGELOG，核对菜单与说明一致，运行 `openspec validate compare-project-docs-with-source --strict`。
- [x] 1.4 用项目级多模块测试复现响应缓存串用及 XML 误匹配，验证独立模块两种访问顺序和原有目录生成规则。
- [x] 1.5 复现后台读取等待期间的外部页面替换，验证 `ProjectSearchComparisonMenuTest` 中不展示旧结果。
- [x] 1.6 验证窄栏对比按钮直达、Esc、跨页与输入变化后提示失效，运行 `ProjectSearchComparisonMenuTest` 与 `ProjectDocumentLibraryUiStateTest` 并复测原生界面。
- [x] 1.7 先复现 150 像素侧栏裁切。用 ProjectDocumentLibraryUiStateTest 检查多档宽度下的状态、更新、筛选、翻页、打开与对比操作，再由隔离 IDEA 快捷键实测。

## 2. 集成验收

- [x] 2.1 运行 `./gradlew test`，核对测试报告及失败数。
- [x] 2.2 使用 `./gradlew runIde` 或隔离原生 IDEA 验证右键及 Shift+F10、双侧只读、未保存编辑、一致提示、切行与退出，不产生项目文件更新。
