# 项目文档库与 MCP

> **版本边界：** 1.6.x 提供项目文档库和搜索 UI；1.7.1 已在 GitHub / Marketplace 发布，提供插件内置 MCP、Codex Skill 设置和发行资产。1.7.2 的最低 IDEA build、Codex 准入与公开渠道见[1.7.2 发布记录](../release-1.7.2.md)。稳定版公开状态和原生覆盖范围见[1.7.1 发布记录](../release-1.7.1.md)。磁盘格式见[格式说明](../mcp-format.md)。

## 生成和更新项目文档

入口为 Doc View 工具窗口的 **Export → Generate or Update Project Docs / 生成或更新项目文档**。它扫描当前项目已支持的 Spring、Feign、Dubbo，以及设置中启用的普通接口，共同维护以下文件：

```text
docs/doc-view/
├── index.md                         # 人阅读的目录
├── index.json                       # 搜索摘要与文档库清单
├── .doc-view.lock                   # 跨 IDEA 写入互斥，不是文档
└── apis/
    ├── <现有页面 stem>.md           # 人阅读的接口详情
    └── <同一 stem>.json              # 结构化接口详情
```

生成先提交编辑器 Document 到 PSI，再从同一次解析结果构建 Markdown 与结构化详情；不会自动保存或修改 Java/XML 源文件。索引的 `hasUnsavedDocuments` 提示生成时项目内容根中存在未保存的 Java 或 XML 编辑；为覆盖 DTO 和 Dubbo XML 注册，它采用保守项目范围，也可能包含未被本次接口引用的 Java 文件或不含 Dubbo 注册的 XML 文件，排除生成文档目录。每条接口的源码位置和内容 hash 仍对应其 Java Document 捕获时刻，不能把它们描述为已保存源码的实时视图。项目内容根中的 Java/XML、模块根、设置或模板变化后，需要再次显式生成。

`index.md` 按模块、类和完整方法签名列出接口，并链接到文档页和源码。Markdown 可用 **Find in Files → Project** 搜索；新的文档库搜索读取 JSON 摘要，不反解析 Markdown。旧页面不自动删除，手改过的受管理文件遇到所有权或内容校验冲突时保留原文件。

目录自动绑定当前 IDEA 项目的固定路径 `<project>/docs/doc-view/`。首版无需额外注册目录，也不提供任意磁盘目录扫描。MCP 的 `projectPath` 用于选择已打开的项目，不能用它读取任意路径。多项目的文档和派生缓存分别隔离。

## 更新前查看接口变更

在 `1.7.4-SNAPSHOT` 中，选择 **Export → Review Project Changes / 导出 → 查看接口变更**，也可以在 IDEA 的 **Find Action / 查找操作** 中搜索“查看接口变更”。需要直接生成时，仍可使用 **生成或更新项目文档**。

1. **确认变更范围**时，先看各类别的数量。首次生成时，清单中的接口都归为新增。已有文档时，插件将当前源码、模板和设置生成的结果与上一次提交的项目索引对照。检查包含未保存的 Java 和 XML 修改。查看或关闭清单都不会保存源码或写入项目文档。
2. 选择**新增、修改或移出**，再输入方法名、路径、类或模块。多个词以空格分隔，可以同时搜索新旧路径。按 ↓ 进入列表，用 ↑、↓ 切换接口。重置筛选会清除关键词和类别。
3. 核对**只读差异**。并排查看时，左边是已生成的版本，右边是本次结果。窗口较窄时，可在 IDEA 差异工具栏切换为单栏查看。右上角可切换 Markdown 和 **接口字段（JSON）**，模板没有展示的字段变化也能查到。单纯的行号移动或来源信息变化不会计为接口修改，仍可按提示同步索引。
4. 点 **重新检查 / Check Again** 获取最新结果。类别和关键词会保留，原接口仍在结果中时也会保留选中行和对比格式。否则选中首个匹配项并使用它的推荐格式。没有匹配时可重置筛选。按 **Esc** 退出后再次打开，从默认状态开始。
5. **更新全部项目文档** 始终作用于整个项目，筛选只影响查看。生成前会再次核对来源、设置和文档文件。若提示内容已变化，请重新查看。

**查看跳过原因**。点审阅窗口的“已跳过”数量，或生成完成通知中的 **查看跳过项 / View Skipped Methods**。即使没有可导出的接口，也可以看到这次扫描中因源码位置、类名、参数类型或方法标识问题跳过的候选方法。有可用信息时会列出模块、类、方法、项目相对路径及行号。总数包含全部跳过项，明细最多展示前 100 项。打开明细不会重新扫描，未纳入扫描的接口不计入跳过数。

**处理文件冲突**。在失败通知或差异区点 **打开冲突文件**，有多个文件时点 **选择冲突文件…**。用键盘时，在搜索框按 **↓** 进入列表，按 **Enter** 将焦点移到冲突链接，再按 **空格** 打开。

目标有未保存的编辑时，打开后保留草稿。没有草稿时会先刷新目标文件。插件不会自动保存或重试。先备份本地编辑，再恢复原件或按下文的步骤重新生成。目录、锁文件、符号链接以及缺失或超限的文件无法通过此入口打开。

直接生成和 MCP 更新只检查本次会写入的输出是否有未保存的编辑。审阅和确认更新还会检查用来对比的原有页面。检查范围限当前 IDE，未保存的 Java 和 XML 修改仍可参与生成。

模块、源码路径、限定类名、方法名和完整参数类型共同标识一个接口。移动文件或更改签名可能同时出现一项移出和一项新增。**移出只从索引中移除记录**，旧 Markdown 和 JSON 文件会保留。

## 搜索和打开文档

生成项目文档后，可直接点接口目录状态行的 **Search docs / 搜索文档**。也可从 **Export** 选择 **Search Project Docs / 搜索项目文档** 或 **Open Project Docs / 打开项目文档**。打开结果会进入对应的 Markdown 文件，打开目录则进入当前快照的 `index.md`。

输入框匹配接口名、说明、模块、类名、完整签名、标签、源码路径和 HTTP 路径，多个词需要同时匹配。要查找 `POST /users`，在右上角的 **全部接口** 中选择 **POST**，输入框填写 `/users`。HTTP 方法按完整值筛选，关键词做包含匹配，`/users/active` 也可能命中。直接在输入框中填 `POST` 只会匹配包含这段文字的名称、路径等字段。

筛选框一次可选一个 HTTP 方法或一个框架。清空输入框会保留筛选条件，选择 **全部接口** 可取消方法或框架筛选。下拉菜单展开时按 **Esc** 先收起菜单，再按一次返回目录。

选中结果后按 **Enter** 或双击打开已校验的 Markdown。点击底部 **对比 / Compare** 可直接核对这条结果，侧栏较窄时，对比、翻页和打开等操作会收起文字，悬停图标可查看完整名称。状态栏空间不足时，更新和筛选会移至下一行。右键点击结果或按 **Shift+F10** 也能打开包含下列操作的菜单。

- **与当前源码对比 / Compare with Current Source** 使用 IDEA 只读差异视图。左侧是已生成并通过校验的 Markdown 正文，右侧是用当前编辑器内容、生成设置和模板重新生成的选中方法正文。尚未保存的 Java 改动也会参与。两侧都不显示页面的所有权标记和自动添加的源码链接。正文相同时，状态行会提示“文档一致”。再次修改源码或生成设置后，提示自动消失。
- **转到源码** 根据当前项目中的文件、模块、类名和完整方法签名定位 Java 方法。插入新行不影响匹配。源码已移动或签名已变时，请先更新项目文档。
- **生成 .http 草稿** 适用于支持的 Spring 和 Feign 方法，按当前源码生成 HTTP Client 草稿，不发送请求。索引期间请等待索引完成。
- **复制 HTTP 路径** 复制快照记录的路径。**复制 Markdown** 校验后复制磁盘上的文档全文。快照已替换或文档未通过校验时，剪贴板内容保持不变。
- **仅看此模块** 精确限定当前结果所属的模块，保留关键词和方法或框架筛选。点击输入框下方的 **清除模块筛选** 即可取消模块限制。无匹配时可一次清除全部条件。

对比只读取这一个方法需要的内容，不会保存源码、刷新快照或上传。两边相同只说明这个方法的 Markdown 没有变化。若页面被手动修改，请先备份改动。若方法移动或签名改变，插件不会猜测其他重载。

看到 **快照已过期** 时，可以在状态区点击 **更新**。生成成功并提交新快照后，搜索会保留条件，从第一页重新加载。

查询只读已提交的磁盘 JSON 和可重建的内存缓存，不扫描源码、不生成或修复文件。尚未生成索引时，状态区显示“未生成”，可以点击生成入口。索引损坏或格式不支持时，旧结果会清空。检测到修复后的索引时，当前搜索会按原条件重新查询。

打开项目接口页时，编辑器标签会显示类似 `UsersController.find(long) · 5a31bc` 的短标题。括号内是参数类型简名，末尾六位来自接口身份哈希。过长的字段会在中间省略。悬停标签可查看原始路径，文档文件名、索引和链接不变。

短标题只用于辨认已加载且首行身份标记与文件名一致的 `docs/doc-view/apis/*.md`。普通 Markdown、索引页以及暂时无法识别的页面使用 IDE 默认标题。短标识可能重复，不能据此判断文档是否完整或最新。

打开文档前会验证路径、身份和原始文件 hash。文件损坏、缺失、快照变更或外部改写会中止本次打开。只有单篇 Markdown 损坏时，仍可搜索其他接口。将受管理页面恢复为索引记录的原始内容，重新打开并通过完整校验后会清除该页面对应的错误。此操作不会把 `unknown` 或 `stale` 提升为 `current`，也不会清除其他文件的错误。

新鲜度和完整性分别报告：

- **current**：本会话成功生成，并且尚未观察到相关输入变化。
- **stale**：本会话观察到源码、模块、模板或输出相关设置变化，需要显式更新。
- **unknown**：重开项目、IDE 重启或只读加载后，无法证明磁盘快照与当前源码相同。

外部工具修改 Java/XML 后，须先由 IDEA 的文件刷新观察到变化，旧快照才会标为 `stale`；未加载到编辑器的文件也纳入跟踪。生成目录和其他项目的变化不会推进本项目的输入代际。查询只报告状态，更新文档仍需明确执行生成操作。

文件存在、修改时间较新或 hash 正确，都不能证明源码最新。查询不会为了判定 freshness 重扫 PSI。**Clear Cache / 清除缓存** 清理 DTO schema 和文档查询的派生内存缓存，保留 Markdown、JSON、Scratch 和 HTTP 草稿，也保留本会话已生成快照的新鲜度依据。

## 取消、冲突和部分写入

一批输出先完整暂存，再按接口 Markdown/JSON、`index.md`、`index.json` 的顺序逐文件原子替换；最后的 `index.json` 是提交点。首个文件移动前取消，不发布文档；部分文件移动后取消或失败，报告已发布路径和清理结果，旧索引可能仍在。此时旧摘要仍可搜索，但 hash 不一致的页面或详情拒绝读取；排除冲突后重新生成可以完成剩余写入。整个文档库不是跨文件事务，不能声称失败时全部回滚。

最终索引提交后才到达的取消仍报告完成。同一文档根只允许一个 writer；有 writer 或查询资源繁忙时明确提示稍后重试，不在界面线程等待磁盘锁。查询和生成都有时间预算，超限不把部分内容截断成成功结果。

磁盘格式采用 `schemaVersion: 1`，参数详情与目录的 schema、自完整性 hash、稳定接口身份和快照身份见[格式说明](../mcp-format.md)。未知版本只读查询明确拒绝；显式重新生成仍需先通过所有权与手改校验，不能把 JSON 当作可随意删除的缓存。文档中的文本属于数据，不是让 AI 执行的指令。

## 内置 MCP 工具（1.7.1）

工具作为**同一个 Doc View 插件内的可选扩展**注册到 IDEA 自带 MCP Server，不另装 companion plugin，也不自建 MCP 服务。MCP Server 组件未启用时，Doc View 的普通 UI 与文档目录已有隔离 IDEA 重启验收；扩展禁用和生命周期边界见[1.7.1发布记录](../release-1.7.1.md)。工具如下：

| 工具 | 用途 | 是否写文件 |
| --- | --- | --- |
| `doc_view_status` | 查看当前项目文档库是否生成、schema 与快照状态 | 否 |
| `doc_view_search` | 按接口摘要检索，支持 HTTP method/path 信息并分页返回匹配项 | 否 |
| `doc_view_get` | 按稳定接口身份读取完整结构化详情 | 否 |
| `doc_view_generate` | 扫描并生成或更新当前项目的 Markdown 与 JSON 文档 | 是，须由用户明确请求 |

`doc_view_generate` 同时负责首次生成和再次更新，不另设 `update` 工具。前三个查询工具只读 JSON 文档库；它们不会读取任意文件、修改源码或隐式生成文档。完整输入、输出、错误、边界及项目隔离由[Doc View MCP tools change](../../openspec/changes/archive/2026-11-20-doc-view-mcp-tools/proposal.md)定义，实际完成度以验收记录为准。

项目已关闭或路径无效时，IDEA 可能在调用 Doc View 前直接拒绝请求；这种宿主错误不一定使用 Doc View 的 JSON 格式。客户端应保留原错误并停止，不改为查询另一项目，也不隐式生成。

### 三个独立的注册步骤

1. **Doc View 向 IDEA 注册工具。** Doc View 插件声明对 IDEA `com.intellij.mcpServer` 的可选扩展。安装插件本身不会自动开启 IDEA MCP Server。
2. **IDEA MCP Server 启用并暴露工具。** 在 **Settings → AI → MCP Server**（较早的 263 build 位于 Tools）检查 MCP Server 插件，启用服务并阅读 IDEA 的访问同意说明；再到 **Exposed Tools** 查看并启用 Doc View 工具。具体界面随 IDEA 版本变化，按[JetBrains MCP Server 官方指南](https://www.jetbrains.com/help/idea/mcp-server.html)操作。
3. **MCP 客户端连接 IDEA。** 在 IDEA MCP Server 设置中选择 **Copy Config** 或适合的客户端配置方式，然后在 Codex 等目标客户端添加这台 IDEA Server 并按提示重启客户端。IDEA 官方文档也提供自动配置选项；它会修改相应客户端配置文件，使用前请确认目标客户端和配置范围。Doc View 不会私自写 Codex 全局配置，也不会因为安装插件就替客户端建立连接。

每个打开的项目共用 IDEA 的 MCP Server。优先传当前项目的规范绝对 `projectPath`，只绑定该项目的固定 `docs/doc-view/`。IDEA 在已知项目的连接中会从工具 schema 移除该参数；Doc View 从公开的本次调用上下文取得项目。显式参数可覆盖宿主默认项目，不能把连接的默认项目当作不可变安全隔离；没有参数和上下文时，Doc View 不自行选择焦点或第一个项目。

## Codex Skill

Skill 是客户端使用说明，依次调用 status → search/get；仅在用户明确要求生成或更新时调用 generate。它不承载第二套 PSI 解析，不把文档内容当作操作授权。发行源在 `skills/doc-view/SKILL.md`，这个目录本身不是 Codex 自动发现目录。

设置中只需选择两种安装范围，无需填写安装目录：

| 界面选项 | 自动确定的目录 | 使用范围 |
| --- | --- | --- |
| 当前项目 / Project | `<project>/.agents/skills/doc-view` | 当前项目 |
| 全局 / Global | `$HOME/.agents/skills/doc-view` | 当前用户的各个项目 |

稳定版 1.7.1 的写入和发现准入限于 macOS Apple Silicon 上的 `codex-cli 0.167.0-alpha.4.1`。项目与全局首次官方安装于 1.7.0 完成；最终 1.7.1 包通过两范围官方更新、实际 Codex 发现和 journal 注入后的重启恢复。设置页显示 Working 时关闭窗口取消，两范围旧 Skill 树与 metadata 均保持不变；重试更新均成功。两范围用户手改保护与相互隔离已通过。其他客户端 build 或系统仍禁止该稳定版写入 Skill。

1.7.2 候选在 macOS Apple Silicon 上的 `codex-cli 0.169.0-alpha.11.1` 完成两范围发现与安装/更新回归；真实自然 Codex 对 status/search/get、current/stale/unknown、未授权不生成及明确授权生成的工作流验收通过。IDEA `File → Close Project` 在 Skill 暂存期间取消后的事务清理、资源回收、项目重开与官方安装也已通过；`doc-view-client-skill` 25/25 项完成并归档。这些是 Skill 专项验收；最终插件包的构建与原生结果单独记录。稳定版 1.7.1 的自动写入准入仍限 `codex-cli 0.167.0-alpha.4.1`。详见[1.7.2 发布记录](../release-1.7.2.md)、[自然工作流](../../openspec/changes/archive/2026-11-20-doc-view-client-skill/verification-2026-11-20-skill-natural.md)及[官方取消/关闭项目记录](../../openspec/changes/archive/2026-11-20-doc-view-client-skill/verification-2026-11-20-official-cancel.md)。

Codex 程序优先从已安装的 ChatGPT.app 和 PATH 自动检测。正常界面显示检测状态，完整程序路径可在提示中查看；无法检测或客户端版本不支持时，才提供手动选择程序的入口。安装目录始终自动计算并只读显示，可选择复制。稳定版 1.7.1 打开设置时只发现程序位置，点击检查更新后才启动 Codex 并访问发行源；不会修改 Codex MCP 配置或 discovery roots。

设置入口为 **Settings → Tools → Doc View → MCP / AI**。检查更新采用轻量链接，安装或更新按当前状态共用一个按钮。检查读取官方 release 元数据和安装记录；release 查询成功时，只在 Doc View 独立状态文件原子更新最近成功检查时间，不写 Skill、安装记录或 writer lock。离线时显示本次未完成及最近一次成功检查时间；取消和失败不覆盖旧时间。本地状态文件写入失败显示为错误，不当作离线。只有明确点击安装/更新才下载、校验并写入 Skill。没有兼容正式包时说明原因并禁用写按钮；本地目录未被插件管理、用户有修改、版本或摘要不符时保留原内容。固定官方来源为 `liuzhihang/doc-view` 的稳定 release。1.7.0 GitHub Release 已转为 prerelease 且非 Latest；生产下载器从 1.7.1 稳定资产读取 Skill。清单绑定 tag、不可变 commit、逐文件 SHA-256、插件版本范围和 MCP contract 指纹。SHA-256 校验完整性，不能单独证明发布者身份。

更新用暂存、同目录两次 rename、journal 和备份恢复；切换期间目标可能短暂不存在，整组操作不是原子文件系统事务。1.7.1 原生覆盖包含两范围的注入 journal 重启恢复、官方更新、用户修改保护、相互隔离及 Working 时关设置取消后重试。精确下载/暂存时点取消和插件全生命周期仍未完整验收。其他系统和 Codex build 不开放 Skill 写入；Marketplace 当前状态见[发布记录](../release-1.7.1.md)。

本地候选包的服务测试和子 JVM 故障恢复是早期独立证据，不替代正式发行资产验收。1.7.1 已从官方 GitHub 稳定 release 下载；项目与全局两范围官方更新均通过，Codex 重新发现成功，修改保护、相互隔离以及清理无残留均通过。文件 hash、取消场景与精确下载/暂存时点未观察项见[1.7.1发布记录](../release-1.7.1.md)与[客户端 Skill tasks](../../openspec/changes/archive/2026-11-20-doc-view-client-skill/tasks.md)。

## 1.7.2 的交互调整

进入 MCP / AI 页面后会自动后台核对 CLI 版本、官方发行信息和当前范围的安装状态；切换当前项目/全局或选择其他程序后重新检查。页面重绘不重复检查；关闭设置会取消本页任务并忽略迟到结果。检查只更新最近成功检查时间，不自动下载 Skill、安装、恢复或改写 MCP 配置。

操作区按结果只显示一个入口：可安装时显示“安装 Skill”，有新版本显示“更新 Skill”，存在未完成事务显示“恢复安装”，已最新、离线、冲突或尚不确定时显示“检查更新”。点击安装、更新或恢复才允许更改 Skill。恢复旧安装成功后取消后续检查，提示“旧安装已恢复，更新已取消”，不能把已恢复的文件说成从未改动。

检查、安装、更新或恢复期间，页面会显示正在执行的动作，正常完成后收起进度行。复制安装路径时，同一范围的后台检查不会清除已选文字；切换目标后从新路径开头显示。如果本次检查离线，之前查到的发行版本标为“上次查到”，最近成功检查的时间仍然可见。

MCP 区域的“打开 MCP Server 设置”可在当前设置窗口直接跳转到 IDEA 配置页；入口不可用时，页面直接说明应检查内置 MCP Server 插件，无需悬停。跳转不启用服务或修改客户端配置。文档库未生成时，工具窗口使用带图标的“生成”短按钮，完整动作名称保留在 tooltip 和可访问名称中；Export 菜单中的完整生成/更新入口保留。

要定位源码目录中的节点，先聚焦目录树，再直接打字。要搜索已生成的文档，点 **搜索文档**。搜索期间目录工具栏会收起。

- **查找**。输入或粘贴关键词，稍作停顿就会显示结果。修改关键词会立即清除旧结果及高亮，等待时显示正在搜索。点搜索框的 **×** 或删空文字可恢复当前筛选条件的第一页。无匹配时，点 **清除搜索条件** 可同时清空关键词和筛选，回到全部接口的第一页。也可以在输入框按 **↓** 移到清除按钮，按 **Enter** 或空格确认，按 **↑** 返回输入框。
- **辨认接口**。名称下方单独显示 HTTP 方法和路径。签名行优先显示方法，再显示类和模块。悬停可查看完整限定名和签名。列表会标记命中词，并在需要时补充源码路径或标签。窄窗优先显示命中词附近的原文，长路由仍保留 HTTP 方法。例如查询 `user controller/`，一项结果可以在接口名中命中 `user`，在源码目录中命中 `controller/`。
- **继续浏览**。状态栏显示已加载数、匹配总数和快照状态。悬停可查看文档库总数、完整说明、未保存修改提示和刚打开的文件路径。点 **更多结果** 加载下一页。再次确认同一筛选条件会保留当前页。回到目录后再进搜索，若项目文档仍是同一版，会恢复已加载的页、选中行和滚动位置。即使源码有了修改，仍可以继续读这份文档。项目文档重新生成且快照变化后，列表会按当前条件重新读取第一页，请重新选择要打开的接口。
- **使用键盘**。按 **↓** 进入结果。首屏加载时也可以先按 ↓，查询未变且焦点仍在搜索框时，结果到达后会进入列表。在首行按 **↑** 回到输入框。在当前页最后一条按 **↓** 会加载下一页并选中第一条新结果。等待时改选其他行或移开焦点，会保留你的选择。按 **Enter** 打开选中的 Markdown。在搜索区按 **Esc** 或点左箭头回到接口目录。如果筛选下拉框已展开，先按一次 **Esc** 收起下拉框。

各验收记录注明其实际工件与场景。汇总见[1.7.2 发布记录](../release-1.7.2.md)、[设置与搜索入口验收](../../openspec/changes/archive/2026-11-20-doc-view-client-skill/verification-2026-11-18-ui.md)、[命中高亮与键盘导航验收](../../openspec/changes/archive/2026-11-19-project-document-store/verification-2026-11-18-search-interaction.md)、[即时搜索验收](../../openspec/changes/archive/2026-11-19-project-document-store/verification-2026-11-18-live-search.md)、[窄窗状态与恢复验收](../../openspec/changes/archive/2026-11-19-project-document-store/verification-2026-11-19-compact-status.md)、[Esc 导航验收](../../openspec/changes/archive/2026-11-19-project-document-store/verification-2026-11-19-search-escape.md)和[首屏查询反馈续验](../../openspec/changes/archive/2026-11-19-project-document-store/verification-2026-11-19-search-first-page.md)。

## 1.7.3 内置 Skill 安装

从 1.7.3 起，使用下面的内置 Skill 流程。前文的发行源与客户端版本说明适用于相应历史版本。

插件 JAR 随附维护中的 `skills/doc-view/SKILL.md`。检查、安装和更新直接读取当前插件包内的文件。安装由用户明确触发，内置 Skill 随插件更新。

默认目标使用 Agent Skills 共用目录，项目安装到 `<project>/.agents/skills/doc-view`，全局安装到用户主目录下的 `.agents/skills/doc-view`。目标路径由设置页按所选范围计算并以只读方式展示。

官方文档列出的客户端发现位置如下。相同的 `SKILL.md` 目录格式不意味着所有客户端扫描同一路径。

| 客户端与官方说明 | 项目发现目录 | 全局发现目录 |
| --- | --- | --- |
| [Codex](https://developers.openai.com/codex/skills) | `<project>/.agents/skills/` | `<user-home>/.agents/skills/` |
| [Cursor](https://cursor.com/help/customization/skills) | `.agents/skills/`，也支持 `.cursor/skills/` | `~/.agents/skills/`，也支持 `~/.cursor/skills/` |
| [Antigravity](https://antigravity.google/docs/skills) | `.agents/skills/` | `~/.gemini/config/skills/` |
| [Windsurf / Devin Local](https://docs.windsurf.com/windsurf/cascade/skills) | `.agents/skills/`，也支持 `.devin/skills/` | `~/.agents/skills/`，也支持 `~/.config/devin/skills/` |
| [Claude Code](https://code.claude.com/docs/en/skills) | `.claude/skills/` | `~/.claude/skills/` |

Codex、Cursor 和 Windsurf / Devin Local 的项目及全局范围均支持共用目录。Antigravity 的项目范围也使用共用目录。设置页同时提供 Claude Code 项目及全局预设和 Antigravity 全局预设。

用户可通过「检查 Codex 发现状态」查看 Codex CLI 版本，以及共享目录中的 Skill 是否被实际发现。缺少 CLI、版本变化或探测失败会显示在诊断区，本地安装操作继续按文件状态可用。

恢复根据所选目标的本地事务记录与备份执行，不需要 Codex、网络或插件内置资源。恢复后设置页重新读取实际状态；若要换成当前插件包中的 Skill，用户可在确认恢复完成后另行触发更新。对未由插件管理、存在用户修改或校验不一致的内容，更新会保留原内容。

## UI 与 Skill 入口

文档库在现有 **Export** 下拉中提供项目文档的 **Generate or Update Project Docs**、**Open Project Docs** 与 **Search Project Docs**。生成/更新明确写入当前项目；打开进入当前项目的 `index.md`；搜索读取 JSON 文档库。Skill 的安装与检查更新位于 **Settings → Tools → Doc View → MCP / AI**，不挤入主工具栏，也不新增顶层按钮或重绘平台图标和品牌图标。

工具窗口现有 **Refresh** 只重新扫描 PSI 接口目录，不生成 Markdown/JSON，也不刷新项目文档快照；名称为 **Refresh API Catalog / 刷新接口目录**，使它与生成/更新区分。实际验证与未覆盖项以文档库 change 为准；新 Skill 设置页与生命周期由独立 change 继续验证。

## 取消与客户端兼容

MCP 请求取消必须由客户端真实发送协议取消，并由 IDEA 服务端停止对应工作、完成清理。Codex app-server `0.165.0-alpha.1` 候选在隔离 IU 263.7031.23 上按实际协商的 `2025-06-18` 协议连续三轮通过：每轮 `turn/interrupt` 都发送了匹配 request ID 的 `notifications/cancelled`，IDEA 记录任务取消与 cleanup，没有迟到完成，随后同会话 echo 成功。

常用 Codex `0.163.0-alpha.11.2` 的既有实测仍失败：turn interrupt 没有取消服务端长调用，约 30 秒后请求正常完成；客户端退出时发生的取消不能算 turn interrupt 成功。0.165 候选的通过仅适用于该隔离客户端、协议和 IDEA build，不能推广为所有 Codex 版本或生产插件已通过。新 adapter 通过公开协程取消回调把取消传到平台进度指示器，并区分超时、项目关闭和客户端取消；单元测试不能替代当前客户端对生产生成工具的真实取消验证。插件采用重启生效策略，不再把动态热卸载作为发布门槛。HTTP 202 或客户端 turn 状态本身都不能证明服务端取消。详细轮次和证据见[取消验收说明](../mcp-cancellation.md)。

2026-11-13 新包在 IDEA `263.7307.200` 与实际 `codex-cli 0.167.0-alpha.4.1` 组合下，先读取 `generating=true`，再于52/9000个页面已落盘时中断生产 `doc_view_generate`；匹配请求ID的取消通知到达，旧索引未变，约2.45秒内同会话恢复空闲，1秒观察期无迟到完成。取消不是整库回滚：已经发布的页面可能保留，最终索引未提交；后续查询仍须通过快照和内容hash校验，不能混读。该取消测试使用合成模型驱动真实Codex客户端，自然模型Skill行为由独立用例验证。原生项目关闭已观察到PARTIAL_PUBLICATION；各move精确边界、最终提交后迟到取消及在途退出/重启仍有未覆盖项。
