# 接口目录验证记录

2026-12-12，macOS，隔离 IntelliJ IDEA IU-263.7307.200，Doc View 1.7.3。ReadingDemo 含 3 个 Controller、8 个接口，其中两个包都有 `UsersController`，各有两个标题同为「查询用户」的 `find`。

## 原生界面

- 基线 `da8e211` 的同名类和重载行无法从文字区分。候选在约 346 个逻辑像素宽的工具窗口中显示加粗的 `ReadingDemo` 和计数 `(3)`。同名类显示 `billing.api` 和 `customer.api`，独名的 `ReportsController` 沿用原有名称和业务说明。
- 两个 `find` 分别提示 `GET /by-id` 与 `GET /by-name`，`update` 保持简短。英文深色界面用速度搜索 `by-name`，Esc 退出搜索后按 ⌘↓，定位到 billing 包下 `find(String)` 的第 22 行。重新打开后也可用方向键选择该行并跳转。
- 在英文 Islands Dark 下核对模块计数，在中文 Islands Light 下用 Home 和方向键选中方法。选中行的提示和说明与主文字使用相同前景，其他行的提示仍为次要文字。

## 回归与边界

`ApiTreeNavigationTest` 覆盖同名类、父子包名、计数刷新、重载区分、无区分价值的映射、速度搜索及文档路径。`ApiTreeRefreshTest` 覆盖选中和取消选中的颜色、刷新与释放。过长的 Java 方法名在窄窗口中仍可能超出可视区域，完整签名可从悬停提示和速度搜索获取。

## 集成验证

本次全量测试实际执行 103 个测试套件、634 项测试，失败、错误和跳过均为 0。其中目录导航及刷新两个套件共 20 项。构建和插件配置检查通过。Plugin Verifier 对 IU-263.7307.200 的结论为 Compatible，仍有 16 处实验 API 使用。OpenSpec 严格校验通过 39 项。
