# 项目文档标签验证记录

2026-12-12，macOS，隔离 IntelliJ IDEA IU-263.7307.200，Doc View 1.7.3。先用基线 `da8e211` 在 ReadingDemo 生成 8 个接口的项目文档，再用候选插件搜索、打开及切换这些页面。

## 原生界面

- 原标签含完整文件名及 64 位哈希。相同窗口内，报表页改为 `ReportsController.latest() · 733802`，标签宽度从约 710 减到约 270 个逻辑像素。超长方法呈现为 `ReportsController.createDai…entPeriod() · 76ca7c`，正常长度的方法保留全名。
- 英文界面搜索 `/by-id` 命中两条，同签名的两个页面分别显示 `UsersController.find(long) · d67513` 和 `UsersController.find(long) · 107fe9`。中文浅色界面通过方向键和 Enter 打开 `customer /by-id`、`billing /by-name` 和 `latest` 的匹配结果，核对短标识、参数类型与实际打开路径一致。
- 普通文档仍显示 `Overview.md`。重启后已加载的接口页仍显示短标题，原生编辑器和打开提示中保留完整文件名。用初次生成的 `index.json` 哈希和索引中 17 个资源的 SHA-256 逐一复核，18 个文件均未改变。

## 回归与边界

`ProjectDocumentTabTitleProviderTest` 覆盖平台注册、重载、泛型和可变参数、Unicode 缩略、异常标记、未缓存文档、路径和文件名不匹配。未覆盖每种标签布局。六位标识仅辅助阅读，标签栏空间不足时 IDE 仍可能截断标题。

## 集成验证

本次全量测试实际执行 103 个测试套件、634 项测试，失败、错误和跳过均为 0。其中标签提供器套件 7 项。构建和插件配置检查通过。Plugin Verifier 对 IU-263.7307.200 的结论为 Compatible，仍有 16 处实验 API 使用。OpenSpec 严格校验通过 39 项。
