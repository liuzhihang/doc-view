# Markdown Generation Contract

## Purpose

定义 Doc View 从真实 Java PSI 构建 `DocView` 并通过默认模板生成 Markdown 的自动化回归基线，以及测试发现和运行时依赖隔离要求。

## Requirements

### Requirement: 自动化测试发现门禁

仓库的 Gradle `test` 任务 SHALL 执行可发现的 Doc View 契约测试，并 MUST 在没有发现任何测试时失败。

#### Scenario: 契约测试存在
- **WHEN** 维护者执行 `./gradlew test`
- **THEN** Gradle 发现并执行至少一个 Doc View 契约测试
- **AND** 测试报告记录该测试结果

#### Scenario: 测试被意外移除
- **WHEN** 测试源码中不存在 Gradle 可发现的测试
- **THEN** `test` 任务以零测试门禁失败

### Requirement: Spring PSI 到 DocView 基础契约

契约测试 SHALL 使用 IntelliJ Java PSI 解析最小 Spring Controller fixture，并 SHALL 通过生产 `SpringDocViewServiceImpl` 构建 `DocView`，再用项目默认模板检查可观察 Markdown。不得用手工 DTO 或 mock PSI 替代该链路。fixture 中 Spring 注解默认值 SHALL 与真实 Spring Web API 一致，尤其包括 `RequestParam` 和 `RequestHeader` 完整的 `defaultValue` 未设置哨兵。

#### Scenario: 带 query 参数的基础 GET 接口
- **WHEN** fixture 声明带类级路径和方法级路径的 `@RestController`/`@GetMapping` 方法、无 `@RequestBody` 的 `@RequestParam(name = "id") String id` 以及单字段响应 DTO
- **THEN** `DocView` 的标题、名称、描述、路径 `/api/users` 和 method `GET` 符合 fixture 契约
- **AND** `DocView.contentType` 保持内部兼容值 FORM
- **AND** query Param `id` 的类型为 `String`，描述来自 `@param`，Spring 缺省 `required=true` 映射为必填
- **AND** Header 列表不包含由默认 FORM 推断出的 `Content-Type`，对应 Markdown golden 也不输出该错误 Header
- **AND** response body 包含 fixture 声明的响应字段、类型和描述

#### Scenario: 默认 Spring 绑定值不被误认为自定义 defaultValue
- **WHEN** 直接方法参数使用 `@RequestParam(name = "q")` 或 String `@RequestHeader(name = "X-Trace")`，没有显式 `required` 或有效 `defaultValue`
- **THEN** Spring 缺省 `required=true` 映射为必填
- **AND** 显式 `required=false` 或非哨兵 `defaultValue` 仍按 Spring 规则映射为可选

#### Scenario: 仅移除推断出的无 body GET/HEAD FORM Header
- **WHEN** Spring GET 或已解析为 HEAD 的方法没有 `@RequestBody`
- **THEN** Header 列表不生成推断的 FORM `Content-Type`
- **AND** 保留显式请求头，内部类型不变

#### Scenario: 无请求体的映射
- **WHEN** Spring 方法没有请求参数，或只含 PathVariable、RequestHeader、普通 RequestParam，且没有显式表单或 JSON 请求体
- **THEN** 不生成推断的表单 Content-Type，包括 GET、HEAD、POST 和 DELETE
- **AND** DocView.contentType 内部值不变，显式字符串请求头不被重复添加或覆盖

#### Scenario: JSON 请求体或显式表单
- **WHEN** 声明 RequestBody，或非 GET/HEAD 方法带表单参数并声明 application/x-www-form-urlencoded
- **THEN** 未显式提供同名请求头时生成对应的单个 JSON 或表单 Content-Type
- **AND** 方法 consumes 优先于类声明，未注解的传统表单对象保留既有表单推断

### Requirement: 默认 Markdown golden 契约

契约测试 SHALL 使用项目默认 Spring Velocity 模板渲染同一个生产 `DocView`，并 SHALL 将完整 Markdown 与版本控制中的 UTF-8 golden file 精确比较。对无 body 的基础 GET，golden SHALL 不含推断出的 FORM `Content-Type` Header；除该有针对性的行为修正外，章节顺序、标题、描述、参数、请求示例、响应字段与示例 SHALL 保持既有输出。

#### Scenario: 渲染基础 GET 接口
- **WHEN** 基础 Spring GET fixture 被转换为 `DocView` 并调用 `DocViewData.markdownText`
- **THEN** Markdown 与更新后的 golden 完全一致，且 Header 区不包含推断的 `application/x-www-form-urlencoded`
- **AND** 比较仅统一仓库文件的行结束符，不忽略正文空格、空行或表格内容差异

### Requirement: 测试依赖与运行时隔离

IntelliJ Platform test framework、测试类、注解桩、fixture 和 golden data MUST 仅用于测试，MUST NOT 成为插件运行时依赖或打包内容。

#### Scenario: 构建插件分发包
- **WHEN** 维护者执行 `./gradlew buildPlugin`
- **THEN** 插件 ZIP 构建成功
- **AND** ZIP/JAR 条目不包含契约测试类、testData 或 IntelliJ 测试框架依赖

### Requirement: 基线范围保持有限

本 capability SHALL 只固定当前 Spring 基础链路，不得把未覆盖框架或数据形状描述为已验证，也不得借测试基线修改生产行为。

#### Scenario: 基线验证通过
- **WHEN** 基线测试和构建门禁通过
- **THEN** Spring、Feign、Dubbo、DTO、模板、上传、导出、设置和 UI 的生产文件保持未修改
- **AND** Feign、Dubbo、请求体、递归、泛型、集合、Map 和 OpenAPI 3 行为仍由后续独立 change 覆盖

### Requirement: 正确解析声明路由与字段示例

Spring 通用路由 SHALL 取首个显式 HTTP 方法，Feign SHALL 记录类级 path 前缀。Dubbo SHALL 收集所有支持的调用参数。DTO 示例 SHALL 按字段类型识别枚举及接口。

#### Scenario: Spring 或 Feign 声明路径及方法
- **WHEN** 方法声明 RequestMethod.POST，或 Feign 接口声明 path
- **THEN** 文档分别显示 POST 或含此前缀的路径

#### Scenario: 多参数 Dubbo 与 DTO 枚举
- **WHEN** Dubbo 方法声明两个可文档化参数，或 DTO 包含枚举字段
- **THEN** JSON 示例包含两个参数或代表该字段的有效枚举值

#### Scenario: 两个 Dubbo 对象参数含同名字段
- **WHEN** Dubbo 方法含多个参数，且两个复杂对象的字段同名
- **THEN** 分别在各参数名下保留对象字段，标量同样保留各自参数名
- **AND** 单个复杂对象参数沿用字段平铺格式

### Requirement: 业务标题与批量文档文件名分离

整类生成时，模板变量 `$DocView.name` SHALL 展示解析出的原始业务标题，预览、复制及同一篇导出 Markdown 使用相同正文。仅用于去重的名称仍按照已有规则保留在 DocView.name 和导出文件名中。

#### Scenario: 业务标题相同的两篇文档
- **WHEN** 两个接口都以“用户信息”为标题，后者的文件名通过添加后缀去重
- **THEN** 两者的 Markdown 正文标题均为“用户信息”，后者的导出文件名和内部名称仍有去重后缀
- **AND** 原有上传定位字段、用户模板文本及其他变量不变

#### Scenario: 原名与去重模式相似
- **WHEN** 用户手写标题本身为 `User_abcde1`
- **THEN** 标题逐字保留，不通过截断或正则表达式推测原名
