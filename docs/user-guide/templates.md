# Markdown 模板教程

[← 用户指南首页](index.md)

模板设置完整路径为 **Settings → Tools（工具）→ Doc View → 模板与输出（Template and Output）**；IDE 菜单译名可能不同。本文按“选择模板 → 插入变量 → 预览 → 保存”说明操作，并提供标题和参数表的修改示例。

修改前可先备份自己的 Spring/Dubbo 模板，方便比较或恢复。

## 保存、Reset 与取消

模板配置按最近一次保存状态处理：

- **Apply / OK** 先按 Spring、Dubbo 的顺序检查两份模板语法。通过后一起保存两份模板和输出选项，包括分表、合并导出和两个前缀。若有语法错误，会返回第一个出错的模板，保留全部草稿，本页的改动都不会写入。修正后重新应用即可。
- **Reset（IDE 设置界面显示 `Revert changes`）**：恢复最近一次已保存（Apply/OK）的模板和输出选项；它不是“恢复出厂默认”，也会丢弃当前尚未应用的编辑。
- **Cancel**：丢弃尚未应用的编辑。如果先 Apply，再继续编辑后按 Cancel，前一次 Apply 的内容仍保留，只有后续草稿被丢弃。

模板状态修复的原生保存与重启记录见[验证记录](../../openspec/changes/archive/2026-11-09-fix-template-settings-lifecycle/verification.md)。模板编辑、变量插入、预览和设置界面的检查记录见[配置验证记录](../../openspec/changes/archive/2026-11-09-doc-view-configuration/verification.md)。

## 选择哪份模板

当前代码以 Dubbo 为单独分支：Dubbo Service 使用 Dubbo 模板，其他 Doc View 类型走 Spring 模板；Spring Controller 和 Feign 风格接口因此使用 Spring 模板。进入 Template and Output 设置页后，分别编辑 Spring 和 Dubbo 标签页。生成文档时由插件按接口类型选择，用户不需要在生成时手动切换模板。

## 模板生效范围

基于 `DocViewData.markdownText()` 的预览、复制、导出以及 ShowDoc、YuQue 上传会使用当前接口对应的自定义模板。YApi 上传由 `YApiServiceImpl` 单独组装请求字段和返回结构，描述正文使用 `buildDesc()` 生成的固定 Markdown，不调用 `DocViewData.markdownText()`；改这里的模板不会改变 YApi 上传布局。

## 第一次修改模板

1. **选择模板**：在 **Template and Output → 模板编辑** 选择 Spring 或 Dubbo。默认只显示编辑区，为模板留出空间。
2. **插入变量**：先将光标放在目标位置，再点编辑器右上角工具栏的变量图标（“显示模板变量”）。按英文属性名或当前界面的名称/说明搜索；例如 `requestExample`、中文界面的“请求示例”或英文界面的“Request example”。选中变量后查看完整表达式和用途说明，再点“插入变量”。插入完整的 `${DocView.…}`；若编辑器有选区，所选内容会被替换。完成后可收起变量目录。
3. **预览结果**：点击右上角的预览图标（悬停显示“预览 Spring”或“预览 Dubbo”）。当前内容区域切换为渲染 Markdown，图标变为“编辑模板”；固定样例展示更新用户资料的操作，Spring 使用 `PUT /api/demo/users/{userId}`，Dubbo 使用 `DemoUserService.updateUser`。可对照字段表和 JSON 核对请求中的 `user.active`、响应中的 `user.userId` 及两侧的 `user.displayName`。示例说明跟随界面语言，标题等静态文字取自当前模板。样例不读取项目源码，不联网，也不保存模板。
4. **检查错误**。出现语法错误时，点击 **定位错误** 返回原草稿。解析器提供行列时，光标会移到对应位置。若仅提示示例渲染失败，可点击 **编辑模板** 检查依赖示例数据的表达式。保存检查只解析语法，不执行模板，示例渲染失败本身不会阻止保存。
5. **保存并核对实际接口**。点击 Apply / OK 保存后，用项目里的接口生成文档，核对真实输入。需要放弃未应用的修改时，点击 Cancel 或使用 Revert changes。

页头说明旁的 `?` 提供模板指南链接。预览与变量操作位于编辑器右上角的紧凑图标工具栏，支持悬停说明和键盘访问。变量目录展开后可通过分隔条调整编辑器和目录的宽度；预览与编辑使用同一内容区域，保留当前框架、草稿和光标。Markdown 源码、Velocity 引用和指令有主题适配高亮；预览中的 JSON 代码块也支持高亮。

打开编辑器右上角的 **更多** 菜单，选择 **恢复当前模板** 只会替换选中框架的草稿，另一份草稿保持不变。选择 **恢复全部默认模板** 会替换 Spring 和 Dubbo 两份草稿。两项都需确认，取消确认会保留预览、草稿和光标。确认后返回编辑区，点击 Apply / OK 后才会保存。

在 **输出选项** 里修改分表方式、固定前缀或逐级前缀，字段示例会立即更新。完整的 Spring 和 Dubbo 预览使用已保存的输出选项。点击 **应用** 后，已打开的预览会自动刷新，无需退出再进入。批量导出旁的文件示例只用于说明文件组织方式，切换合并选项不会影响单接口预览。详见[设置说明](settings.md#文档设置与导出)。

模板样例和接口弹窗使用相同的紧凑间距。切换回编辑区可查看模板原文。预览的折行和间距不会写进模板、复制内容或导出文件。

## 内置模板

下面两段是随插件提供的内置模板，可分别复制到对应标签页。Dubbo 模板不单列 Header 和 Param，而使用 Body 参数变量。

**Spring / Feign**

    **接口名称:**

    ${DocView.name}

    #if($DocView.classDesc != "")**类说明:**

    ${DocView.classDesc}

    #end**接口描述:**

    ${DocView.desc}

    #if($DocView.since != "")**生效时间:**

    ${DocView.since}

    #end#if($DocView.version != "")**接口版本:**

    ${DocView.version}

    #end**请求路径:**

    ${DocView.path}

    **请求方式:**

    ${DocView.method}

    **请求参数:**

    - Header

    ${DocView.requestHeader}

    - Param

    ${DocView.requestParam}

    - Body

    ${DocView.requestBody}

    **请求示例:**

    ${DocView.requestExample}

    **返回参数:**

    ${DocView.responseParam}

    **返回示例:**

    ${DocView.responseExample}

**Dubbo**

    **接口名称:**

    ${DocView.name}

    #if($DocView.classDesc != "")**类说明:**

    ${DocView.classDesc}

    #end**接口描述:**

    ${DocView.desc}

    #if($DocView.since != "")**生效时间:**

    ${DocView.since}

    #end#if($DocView.version != "")**接口版本:**

    ${DocView.version}

    #end**请求路径:**

    ${DocView.path}

    **请求方式:**

    ${DocView.method}

    **请求参数:**

    ${DocView.requestBody}

    **请求示例:**

    ${DocView.requestExample}

    **返回参数:**

    ${DocView.responseParam}

    **返回示例:**

    ${DocView.responseExample}

## 十二个内置文本变量

模板上下文根对象名是 `DocView`。以下字段均为 `String`：前六个提供接口元数据；后六个由插件预先生成 Markdown 或示例代码。

### 接口元数据

- `${DocView.name}`：接口名称；直接使用解析结果，不保证未提供时为空串。
- `${DocView.desc}`：接口描述；直接使用解析结果，不保证未提供时为空串。
- `${DocView.classDesc}`：类 Javadoc 首行之后的普通正文，不包含 block tags；与方法描述独立。已有自定义模板可手动加入此变量，或备份后恢复默认模板。
- `${DocView.since}`：接口方法 Javadoc 的 `@since` 内容，可以是生效时间或版本；未声明时为空串。
- `${DocView.version}`：接口方法 Javadoc 的 `@version` 内容；未声明时为空串。
- `${DocView.path}`：接口路径文本；Dubbo 下的含义取决于解析结果，不一定是 HTTP URL。
- `${DocView.method}`：接口方法文本；直接使用解析结果，不保证未提供时为空串。

### 已生成的文档片段

- `${DocView.requestHeader}`：Header Markdown 表格；没有 Header 时为空串。
- `${DocView.requestParam}`：Param Markdown 表格；没有 Param 时为空串。
- `${DocView.requestBody}` 表示 Body 参数 Markdown，没有参数时为空串。默认在同一张表递归展示子字段，也可以按嵌套对象分表。
- `${DocView.requestExample}`：带 Form / JSON 代码围栏的请求示例。Form 或 Body 只有一项时只输出该项；两者都没有时为空串。不要再套代码围栏。
- `${DocView.responseParam}` 表示返回参数 Markdown，没有参数时为空串。默认递归包含子字段，遵循相同的分表设置。
- `${DocView.responseExample}`：带 JSON 代码围栏的返回示例；源示例为空或全为空白时输出空串。不要重复套代码围栏。

“空串”表示 DTO 明确生成空字符串；`name`、`desc`、`path`、`method` 是直接拷贝的源字段，不能仅凭变量清单假定缺失值会被转换为空串。若希望某个可选段落完全不出现，可在模板里用 `#if` 条件包住标题和变量，并在虚构输入上先验证。

方法标签只作用于该接口，不自动继承类级标签；实体字段使用各自的标签。内置模板仅在元数据非空时显示对应段落。已有自定义模板不会被替换，可自行插入 `${DocView.since}`、`${DocView.version}` 或使用上面的条件段落；需要使用新版内置模板时，先备份自定义内容，再选择“恢复当前模板”。

变量目录还提供 `${DocView.type}`，值为 `SPRING` 或 `DUBBO`，表示框架分类，不是 HTTP method。结构化列表需要用 `#foreach` 等指令遍历；直接插入列表表达式不会生成自定义表格。

## 结构化参数列表与字段

需要自己改表格列时，用结构化列表逐项渲染，而不是拆解已生成的 Markdown 字符串：

- `DocView.requestHeaderDataList`：请求 Header，没有层级子字段。
- `DocView.requestParamDataList`：请求 Param，当前为平铺列表。
- `DocView.requestBodyDataList`：请求 Body，可能包含 `childList`。
- `DocView.responseParamDataList`：返回参数，可能包含 `childList`。

每个元素是 `DocViewParamData`，常用字段如下：

- `name` (`String`)：参数名；`type` (`String`)：参数类型。
- `required` (`Boolean`)：是否必填；`example` (`String`)：示例值；`desc` (`String`)：描述。
- `since` / `version` (`String`)：实体字段自身 Javadoc 的生效时间或起始版本、版本；普通标量参数沿用方法标签。
- `prefixSymbol1` / `prefixSymbol2` (`String`)：Body / 返回字段的层级前缀。
- `childList` (`List<DocViewParamData>`)：下一层字段。

不要把 `psiElement` 当作模板字段使用：它是内部 PSI 引用，不是稳定的文档字段。缺少参数时各列表为空列表，`#foreach` 不会生成数据行。

下面的循环展示一个简单的 Param 列表：

    #foreach($param in $DocView.requestParamDataList)
    - $!{param.name} | $!{param.type} | $!{param.example} | $!{param.desc}
    #end

Body 和返回列表可能嵌套。只遍历 `DocView.requestBodyDataList` 或 `DocView.responseParamDataList` 的最外层时，子字段不会自动展平；若需要保留所有层级，继续遍历 `childList`。也可以继续用内置的 `${DocView.requestBody}` / `${DocView.responseParam}` 字符串，插件已为这两项递归生成 Markdown。

下面是可选的递归宏示例：它把 Body 的每一级输出成同一张表的行，并在名称前保留插件构建的层级前缀。宏声明要放在调用之前。`TemplateGuideExamplesTest` 会从本页提取该代码，覆盖三层嵌套、必填/非必填和空列表；设置页手工检查范围见上方的验证记录。无需自定义列时，可以直接使用预渲染字符串。

    |参数名|类型|必填|示例|描述|
    |---|---|---|---|---|
    #macro(renderRows $items)
    #foreach($param in $items)
    |$!{param.prefixSymbol1}$!{param.prefixSymbol2}$!{param.name}|$!{param.type}|#if($param.required)是#else 否#end|$!{param.example}|$!{param.desc}|
    #renderRows($param.childList)
    #end
    #end
    #renderRows($DocView.requestBodyDataList)

Velocity 宏和指令语法可参考 [Apache Velocity VTL Reference](https://velocity.apache.org/engine/2.3/vtl-reference.html)。实际插件使用 IDE 提供的 Velocity 运行环境；此处以已执行的 IU 261 fixture 为依据，未声称其他 IDE 版本或任意自定义模板都已验证。

## 示例一：把接口名称改成 Markdown 标题

在模板中找到接口名称部分，将原来的名称标签和变量替换为：

    # ${DocView.name}

虚构输入：`name` 为“查询用户”。预期该处输出：

    # 查询用户

这只改变生成文档里的标题格式，不会改 Java 方法名。

如果预览中缺少二级标题，检查模板中是否直接写了 `##`。Velocity 会把它当作单行注释。用 `#[[...]]#` 包住两个井号，变量仍放在外面，就能生成 `## 查询用户`。

    #[[##]]# ${DocView.name}

## 示例二：删减 Param 表列

在 Spring 模板里，用下面内容替换原来的 Param 标题及 `${DocView.requestParam}`。例子保留参数名、类型、描述三列，删除默认表格中的必填和版本列：

    **请求参数（Param）:**

    |参数名|类型|描述|
    |---|---|---|
    #foreach($param in $DocView.requestParamDataList)
    |$!{param.name}|$!{param.type}|$!{param.desc}|
    #end

虚构输入：Param 列表只有一项，`name` 为 id、`type` 为 `String`、`desc` 为用户编号。预期表格行是：

    |id|String|用户编号|

该示例只渲染 Param 列表。若你要删减 Body 或返回参数表的列，可把列表换成 `DocView.requestBodyDataList` 或 `DocView.responseParamDataList`，并像上一节那样递归 `childList`；只遍历最外层会漏掉嵌套对象的子字段。标题、Param 表格与递归宏示例已通过同一个直接读取本页代码段的测试类验证；内置模板示例也与资源文件逐字核对。

## 输出为 `ERROR` 时

`VelocityUtils` 在 `evaluate()` 返回失败时会返回字面文本 `ERROR`；这个返回值本身不包含模板行号或原因。源码还配置了 Velocity 日志类别，但用户指南不能从 `ERROR` 文本推断具体错误，也不能保证其他异常都显示相同文本。

可以按以下有限步骤排查：

1. 如果要保留出错时的编辑草稿，先把当前模板全文另存为文本。`Reset` 会丢弃未应用草稿并回读最近一次已保存的模板；只有准备放弃这份草稿时才使用。`Cancel` 会丢弃未应用内容，已成功 Apply 的内容会保留。
2. 检查最近修改的 `#if` / `#foreach` / `#macro` 是否配有对应 `#end`，变量拼写是否来自本页列出的字段。
3. 若有可信备份，确认两份模板区分 Spring 与 Dubbo，再考虑恢复对应文本；内置默认模板可从本页复制，但这会覆盖自定义内容，操作前先保留原文。
4. 若找不到可信备份、页面文本与项目配置不一致或 ERROR 持续出现，保留可用文本并请维护者检查具体 IDE 日志和项目配置；尚未确认模板内容前不要 Apply/OK。

模板设置的示例预览单独显示错误；Velocity 提供行列位置时会包含对应位置。预览使用固定样例，不扫描当前项目，也不验证真实平台上传；要判断项目结果，应再用目标接口生成文档。
