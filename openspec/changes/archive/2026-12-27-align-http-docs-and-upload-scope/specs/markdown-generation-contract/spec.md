## MODIFIED Requirements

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
