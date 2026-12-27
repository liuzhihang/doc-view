# 单接口文档对比验证

## 1.1、1.2 和 1.5 生成与行操作

2026-12-12，使用 JBR 25 和 IU 263.7307.200。旧菜单先出现 Missing compare action，未保存编辑、重复选择和根路径别名通过项目级测试检查。修正后，在独立副本运行以下 5 组，JUnit XML 分别为 4、1、3、39、17 项，合计 64 项，未失败、未跳过。包含未保存编辑、两侧差异内容、模板、相同正文、错页校验、选择往返与导出格式。测试截获 Diff 请求，未使用原生查看器。

```sh
./gradlew --offline --no-build-cache --no-configuration-cache --no-parallel test \
  --tests '*ProjectSearchComparisonTest' --tests '*ProjectSearchComparisonMenuTest' \
  --tests '*ProjectSearchSourceTest' --tests '*ProjectDocumentLibraryUiStateTest' --tests '*ProjectDocumentExporterTest'
```

主工作区又模拟了生成当前方法时由外部改写磁盘页面，原用例预期 1 次 Diff，实为 2 次。将唯一一次索引与页面核验移至渲染完成后，确认修改过的页面保持原样、仅提示不一致。与参数编辑器回归合并执行的 7 组 48 项全部通过。

## 1.4 多模块响应缓存和 XML 声明

2026-12-12，在 ddbd358 的独立非 Git 副本上使用 JBR 25 和 IU 263.7307.200 测试。限定本节修改，未混入其他并行功能。

- RED。扩充既有 DubboMultiModuleCatalogTest 后，3 项均失败。两个独立模块定义同名 sample.Result，先生成 A 再生成 B，Spring 和 Dubbo 都预期返回字段 secondOnly 却得到 firstOnly。XML 场景关闭普通接口后，无依赖关系的另一模块同名接口仍被判断为可生成。
- GREEN。缓存键加入生成方法所属模块名，不保存模块或 PSI 对象。单篇判断和目录发现按 XML 所属模块的依赖范围解析接口。测试分别覆盖 A → B → A 及清缓存后的 B → A → B，验证响应字段、生成 Markdown 和 XML 正反例。
- 回归使用下列命令，XML 读回 6 个测试类共 25 项，失败、错误、跳过均为 0。仅验证生成服务、缓存及 XML 判断，不代替原生搜索对比和合并候选验收。

```shell
./gradlew --offline --no-parallel --no-build-cache --no-configuration-cache --console=plain test --tests '*DubboMultiModuleCatalogTest' --tests '*DubboXmlPsiTest' --tests '*GenerationCancellationPublicationTest' --tests '*ClearCacheActionTest' --tests '*GenerationPerformanceBaselineTest' --tests '*YApiSchemaCacheContractTest'
```

## 直接对比与提示过期

英文 Islands Dark 原生项目包含两个同名重载和一个独立方法。以第一次全量构建包从右键和 Shift+F10 菜单执行对比。正文相同只给出行内提示。修改编辑器中的方法注释，左侧为原有文档，右侧为尚未保存的修改，不包含页面包装。两栏键入均被 IDEA 以只读提示拒绝。关闭 Diff 后选中行保留，切行和 Esc 返回正常。对比时源文件磁盘内容未变，退出后比对生成目录的 8 份文件及锁文件，内容哈希、大小、修改时间和文件编号全部相同。

在该界面还发现修改源码后旧的一致提示仍留在状态行。针对失效反馈、底部按钮与键盘返回新增或扩展的 3 项检查均先失败。修正后与编辑器、消息资源合跑 82 项全部通过。其中 ProjectDocumentLibraryUiStateTest 40 项，包含有分页时 520、320、520 三种宽度下的布局、选择启停和搜索按钮的 Esc 返回。

## 1.6、1.7 与 2.2 的原生复测

2026-12-12，在隔离的 IDEA IU 263.7307.200 上使用虚构项目。先在中文 Islands Light 把工具窗口连续缩窄三档到约 150 个逻辑像素。原先更新按钮显示不全，底部对比按钮不可见。用 ProjectDocumentLibraryUiStateTest 复现时，两项用例均失败。修复底部后顶部筛选右边界仍超过可用宽度。将状态和操作分行并让筛选器使用剩余宽度，两个用例通过，覆盖含翻页的底部 520、320、220、138 和过期状态栏 520、240、150 多档宽度。

- 中文界面输入 status，点击对比后行内显示“文档一致”。在编辑器修改该方法注释且不保存，原提示消失，显示“快照已过期”。缩窄三档后仍能操作更新、过滤、对比和打开 Markdown。直接从底部对比，左右两侧均拒绝键入，提示只读。对比期间磁盘上的 Java 文件保持原样。关闭差异视图并撤销源码修改，再从底部打开，标签为 CustomerController.status() · ea342e。
- 生成完成、窄栏对比、差异视图打开以及关闭后，逐一比较 9 个文件（含锁文件）的 SHA-256、大小、文件编号和修改时间，完全相同。选 GET 并显式更新后只有 index.json 发生变化，关键词、筛选及选择保留。Esc 返回目录。
- 英文 Islands Dark 使用 24 个接口，输入 Parcel 从命中 21 个开始。窄栏首批显示 20 个，底部翻页、对比、打开图标均在可见区域。点击 More results 后为 21/21，保留原选择并隐藏翻页。用方向键选到第 21 条，对比显示 No differences，打开的是 SecondPageController.parcel21() · 1c7cef。关闭文档和加宽窗口后保留搜索词、选中项，Esc 可返回。退出前后相同的 51 个文件（含锁文件）均未改写。

## 集成结果

直接对比、分页与窄栏实测之后，最终 JAR 的类文件变化仅涉及参数弹窗。对比、定位、工具窗口、文档读写相关类逐字节相同。最终全量中 ProjectDocumentLibraryUiStateTest 的 41 项、ProjectSearchComparisonMenuTest 的 1 项与 ProjectSearchComparisonTest 的 4 项全部通过。完整构建与平台范围见[三项变更的最终集成校验](../2026-12-27-review-parameter-edits-before-writeback/verification.md#三项变更的最终集成校验)。
