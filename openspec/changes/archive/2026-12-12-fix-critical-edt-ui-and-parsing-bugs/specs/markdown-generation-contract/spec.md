## ADDED Requirements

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
