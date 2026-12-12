# 普通 Markdown 导出验证

## 隔离测试

2026-12-12，从当前工作树复制构建输入和源文件到独立临时目录，仅同步本 change 后续修改，使用本机 IDEA JBR 25。

```sh
./gradlew test --offline --no-build-cache --no-configuration-cache --no-parallel --console=plain \
  --tests '*BatchExportBackgroundTest' --tests '*BatchExportOverwriteTest' \
  --tests '*DocViewServiceDuplicateNameCompatibilityTest' --tests '*PreviewLifecycleTest'
```

修改生产代码前实际执行 38 项，4 项失败。整类构建与预览泄漏随机名称，导出未按固定后缀命名，清洗碰撞导致文件数少于接口数。补充写入场景并修改实现后，JUnit XML 记录四组分别为 4、7、2、30 项，共 43 项，无失败、错误或跳过。Gradle 测试任务实际执行。增量插桩提示部分未修改表单未找到绑定类，全量构建与原生验收另计。

新增对新文件写入中途取消及文件被替换的检查，写入组 9 项中 1 项先失败。改为排他创建、分块写入并核对文件身份与内容后清理。再次实际执行以上四组测试，JUnit XML 记录 4、9、2、30 项，共 45 项，失败、错误与跳过均为 0。另在工作树回读设置提示的中英文资源，确认同名文件不再提示合并。OpenSpec 单项严格验证和 git diff --check HEAD 通过。

## 原生复核范围

- 在整类预览选择 Export All，先取消目录选择，再确认已有文件清单并检查预览仍可操作。检查清单含全部已有目标，拒绝则不创建其他文件。
- 导出同名不同路由，核对独立正文。检查合并开关、窗口固定 DocView.md 及单篇导出。
- 检查结果通知的明细、打开目录与部分取消，核对实际目标字节。

上述原生场景尚未在本次隔离单元测试中执行。平台上传请求、跨系统或远端卷也不属于这组测试。

## 权限和竞争写入复查

继续使用隔离副本与相同 Gradle 参数，仅保留 BatchExportOverwriteTest 和 BatchExportBackgroundTest 两个过滤条件。只读、保留 0640 模式、确认时权限变化、相同正文替换、原位修改和主动取消准备共 6 个新增场景在旧实现下均失败，修改后两组 19 项通过。另复现了新文件写完后在读回中取消导致计数遗漏，修正后两组分别 15 和 5 项，JUnit XML 无失败、错误或跳过。两份实现和两份测试与工作树逐文件相同。未验证非 POSIX 卷、ACL 和远程卷。

## 2026-12-12 分文件导出原生验收

macOS，隔离的 IDEA IU 263.7307.200，英文深色界面。JAR `3cc9078393e4` 的整类导出产生 `Customer_Details.md`、`Customer_Details (2).md`、`Customer status.md`，正文保留原始标题和不同请求地址。覆盖清单实际分别列出 3 个和 1 个文件。两次取消后 SHA-256、修改时间和文件标识逐个相同。只对本次虚构工程导出的 3 个临时文件确认替换。明细写入 3、失败 0、未执行 0，新文件标识全部变化，内容与第一次导出逐个相同。点打开目录后在 Finder 读到这 3 个文件。

JAR `b826ce8483a9` 复测固定和未固定状态的整批及单篇目录取消、整批覆盖取消。新旧路径不同，拒绝覆盖后仍为旧正文，方向键可继续浏览。部分写入取消、权限和文件抢占由自动化覆盖。

## 中文合并与单篇导出

JAR `67a4ead2a045`，隔离中文浅色项目。类预览全部导出产生 `CustomerController.md`。单篇导出产生 `Customer_Details.md`，只有选中的 `find(String)` 对应的路径。工具窗口菜单“导出全部接口为 Markdown”产生 `DocView.md`。两个合并文件的三个标题和三条路径各出现一次。在本例的单控制器项目中两者 SHA-256 相同。单篇和全目录通知都显示 1 个导出、0 失败、0 未执行，中文明细列出对应文件名。普通导出没有创建项目文档库。

## 开发包集成结果

`1.7.4-SNAPSHOT` 全量执行 689 项测试，零失败、错误或跳过。配置检查、构建和 IU 263.7307.200 的兼容性验证均完成。安装包哈希、实验性 API 使用、候选差异及未验范围见[本轮集成验证](../harden-upload-and-preview-actions/verification.md)。
