# 验证记录

## 1.1 字段写回

2026-12-12，使用 develop 的 ddbd358 独立源码副本、IDEA JBR 25 和本机离线依赖。在旧实现上运行 ParameterWritebackTest 和 OpenApi3SchemaRequiredModeTest，21 项中新增的 8 项失败，复现第二个 Swagger 字段漏写、其他属性丢失、字符串误读、Javadoc 标签丢失及无效批次未正确拒绝。后续为 Java 常量引用补齐测试工程的 java.lang.String，增加只读、脱离项目、空白值和校验注解场景。

```sh
./gradlew --offline --no-parallel --no-build-cache --no-configuration-cache --rerun-tasks test \
  --tests '*ParameterWritebackTest' --tests '*OpenApi3SchemaRequiredModeTest' --tests '*DependencySourceCommentsTest'
```

修复后回读 JUnit XML，三组分别为 10、13、4 项，共 27 项通过，0 失败、0 错误、0 跳过。混合字段在同一文件内完成一次 Undo 和 Redo，预检覆盖集合结构、失效 PSI、只读、非物理副本、索引、危险注释和不支持的 Schema。项目身份有代码检查，未在此组测试中打开两个项目。文件版本、弹窗保留草稿和原生交互另验。

## 1.2 共享声明及必填冲突

2026-12-12，在包含当时工作区源码、未跟踪测试及字段 Javadoc 修正的独立副本中使用 IDEA JBR 25。先单跑 ParameterWritebackTest，14 项中新增 3 项失败，分别复现共享声明的首字段仍可写、校验约束下取消必填未被拒绝、停用必填标签后普通字段仍可提交无效的必填修改。

```sh
./gradlew --offline --no-configuration-cache --no-parallel --no-build-cache test \
  --tests '*ParameterWritebackTest' --tests '*OpenApi3SchemaRequiredModeTest' \
  --tests '*ParamDocMarkdownCopyTest' --tests '*ParamTreeTableViewTest' --tests '*PluginLocalizationTest'
```

修复后回读五份 JUnit XML，依次为 14、13、12、15、6 项，共 60 项通过，0 失败、0 错误、0 跳过。验证共享注解声明的首、中、末字段与普通多字段声明只读，拒绝时同批其他字段不变。启用的必填标签阻止 Swagger 2 将字段改为非必填，停用时允许该变更且保留源标签。仅修改描述、普通字段标签增删和 Schema 模式回归通过。本组不含原生弹窗及全量验证。

## 2. 编辑器草稿与复制

在主工作区使用 JBR 25、IU 263.7307.200、Gradle 离线缓存，回读各轮 JUnit XML。不同轮次的用例数有重叠。

- 表格真实字段与结构节点、相同声明联动和手工恢复用例先失败。修正后表格、嵌套 Markdown、弹窗展示和本地化四组共 31 项通过。加入弹窗草稿、过期来源、空实体及复制回调时初次回归有 5 项失败，修复后与写回规则合并运行 58 项通过。集合测试使用 Java 21 fixture 解析完整 JDK 类型。
- 首个开发包在英文深色 IDEA 中显示 OrderRequest，List 和 Map 的 element、key、value 结构行带锁。修改同一个 OrderLine.value，两个路径都显示蓝点和粗体，修改数为 1。再编辑 number 后计数为 2，点击 Next change、Revert field 后只剩 number。修改 buyer 后一次写回两个 Swagger 字段，保留 example。一次 Undo 全部恢复，一次 Redo 同时生效，最终再次 Undo。实测还发现 Line item 变成 Lineitem，Enter 换行后输入区只显示一行。
- 针对后两项原生发现补充回归，38 项中 5 项先失败。修复了普通字段注释中的词间空格、行内标签、乘号和分行，编辑时按行展开，表格用 ↵ 标记换行。连同依赖源码注释、展示与本地化 6 组共 53 项通过。
- 外部常量 Labels.TITLE 变化时，仅切换必填仍会把旧描述写回。先复现后增加原始值检查，整批保留草稿。另以真实后台任务阻塞 JSON 后发起 Markdown，确认仅最后一次输出生效。与搜索相关测试合并运行 7 组 48 项，全部通过。
- 检查用户指南、README、CHANGELOG、中英文内置页面和消息资源。首次合并检查两份资源各 656 个唯一键，集合相等。128 个本地链接及其中的 15 个锚点无失效目标，Git 差异检查通过。

```sh
./gradlew --offline --no-build-cache --no-configuration-cache --no-parallel test \
  --tests '*ParameterWritebackTest' --tests '*ParamTreeTableViewTest' --tests '*ParamDocMarkdownCopyTest' \
  --tests '*ParamDocEditorPresentationTest' --tests '*DependencySourceCommentsTest' --tests '*PluginLocalizationTest'
```

## 注释回读与编辑器边界

在合并工作区使用 Java 25 语言级别添加两条真实 PSI 用例。初次运行 ParameterWritebackTest 的 16 项中，首行星号和 Markdown 字段均失败。原实现把星号当成装饰，把无结尾符的三斜线文档当成块注释处理，第二行还会带上前缀。修复后补充保留其他标签的用例。该组 17 项全部通过，含原地切换必填与写回后重新读取。与上传窗口、Javadoc、依赖注释、Schema 和本地化合跑，8 组 61 项通过。

第二次英文原生检查时，在 Doc Editor 对两处 Swagger 描述、带 since 标签的普通字段和嵌套字段共 4 项做了修改。Enter 换行、⌘Enter 提交、Esc 取消当前编辑、跳到下一处和整批 Undo、Redo 均生效。两个容器路径下显示完整的 Line item，共用同一修改。共享声明的两个字段不可编辑，空实体下复制和写回不可用。多行编辑框虽能展开，但第二行与下一字段难以区分。先以底部编辑行实测边界缺失，再加随主题变化的外框。与搜索、编辑器及本地化用例合计 82 项通过。

## 2.7、2.8 与 3.1 的原生复测

2026-12-12，隔离 IDEA IU 263.7307.200，使用虚构工程。简体中文 Islands Light 和英文 Islands Dark 下，多行描述编辑时可见随主题变化的焦点边框和换行、提交、取消提示。表格测试另覆盖底部字段的可见范围。中文环境还复核了修改计数、单个还原与只读行。在 Java 25 的三斜线字段注释写入两行中文后，原注释风格和 since 标签保留，一次撤销恢复源文件。

初次英文辅助功能点击 Apply to Source 时，两个 Swagger 2 字段和一个 Javadoc 的结果及撤销均正确，但 IDEA 日志报告 TransactionGuard 写入时机错误。调用栈经 AccessibleActionButton 直接进入写命令。以 ParamDocMarkdownCopyTest 检查动作时机、待写时关闭、再次编辑和来源变化，原实现 16 项中 4 项失败。修复后补充改为复制的测试，与表格、参数窗口和写回契约四组共 55 项通过。

用修复包再次通过同一个辅助功能按钮执行写回。三处修改均生效，原 example 与 since 保留。一次撤销、重做再撤销成功。中文环境在多行编辑中直接用鼠标点击对勾，输入值未丢失。两次测试退出后分别核对完整 Java 文件的 SHA-256，与该次编辑前一致。两次独立启动到退出间的日志均没有 SEVERE、ERROR 或写入时机异常。

## 2.9 操作搜索

2026-12-12，光标位于普通 Java 实体声明中，简体中文 IDEA 的“查找操作”输入“参数编辑”无匹配，输入 Doc Editor 能打开。新增 PluginLocalizationTest 先因名称只有英文而失败。首次调整后，名称和说明的资源测试通过，但原生查找框里全角括号中的 Doc Editor 无法按完整双词命中。把英文原名置前并留出分词空格，单独核对“参数编辑”“参数编辑器”“Doc Ed”和“Doc Editor”，都能选中同一个动作。回归测试改为核对实际通过的完整标题。

重新构建并复核，包内简体中文资源与上述试验逐字节一致。PluginLocalizationTest、ParamDocEditorPresentationTest、ParamDocMarkdownCopyTest 与 WelcomeLocaleTest 合计 33 项通过。中文界面用“参数编辑”和“Doc Editor”分别按回车进入同一实体。英文界面按 Doc Editor 命中原名。两边的说明均提示描述、必填状态及 JSON 和 Markdown。原动作 ID 和可用范围不变。

再从这个包内打开编辑器。英文界面编辑三处，定位并还原第一处，计数降到 2，其余两项保留。重新修改后通过辅助功能入口整批写回，并用一次 Undo、Redo、Undo 核对。中文界面从仍处于编辑中的多行输入框写回并撤销。两个实例启动至退出的日志中均无 SEVERE、ERROR 或写入时机错误。撤销后两个源文件的 SHA-256 分别与各自的初始值相同。

## 三项变更的最终集成校验

2026-12-12，在本地 develop 的 ddbd358 之上合并检查本轮未提交的参数编辑、文档对比和批量回执。使用 JBR 25、Gradle 9.5.0 和 IDEA IU 263.7307.200。

```sh
./gradlew --offline --console=plain --no-configuration-cache --no-parallel --no-build-cache test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks
OPENSPEC_TELEMETRY=0 openspec validate --all --strict
git diff --check HEAD
```

- 回读 JUnit XML，112 组 753 项，失败、错误、跳过均为 0。18 个可执行任务全部执行，配置中停用的 3 个 searchable options 任务跳过。
- Plugin Verifier 1.411 的结论为 Compatible，16 处实验性 API 使用与 ddbd358 报告逐字节一致。仍有 Gradle 弃用提示。两份语言资源各有 660 个唯一消息键，键集合和占位符一致。
- 开发包 SHA-256 为 `96f195c4af2571aebc4b841ccc9f5ca2089c1970f26f5d4dff7b426520fa450b`。包内 464 个类，未包含测试类、WriterService 或其注册，生产代码中无该服务引用。内含 JAR 的 SHA-256 为 `c63534c834640bcb8c665490eb492ad558ae9524deef2bac6ac78bc3fd4815ec`，与最后两次原生入口验证加载的 JAR 一致。
- 隔离实例只验证 macOS、简体中文 Islands Light 和英语 Islands Dark 的上述场景。没有在 Windows 或 Linux 手工测试，未连接真实上传平台，未发布。不同候选的原生覆盖见[文档对比](../2026-12-27-compare-project-docs-with-source/verification.md)与[批量回执](../2026-12-27-retain-batch-upload-receipts/verification.md)。
