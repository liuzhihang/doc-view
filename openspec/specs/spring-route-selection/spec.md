# spring-route-selection Specification

## Purpose
定义 Spring 类级与方法级路由注解到单篇接口文档地址的确定性选择规则，使多路径、常量及 path 别名仍能生成有效示例地址，并使没有可解析路由时的降级行为可预测。

## Requirements

### Requirement: 选择第一条声明路径
系统 SHALL 对类级与方法级映射分别选择显式 value 或 path 的第一条路径，拼接时仅整理前导和连接处的分隔符，保留最后一个非空路径的尾斜杠，不为同一方法自动复制文档。

#### Scenario: 类与方法的数组路径
- **WHEN** 类声明 `@RequestMapping({"/aa/aa", "/bb/bb"})`，方法声明多个 value 路径
- **THEN** 文档地址包含类与方法各自第一条路径

#### Scenario: path 别名与常量
- **WHEN** 类或方法使用 path 属性、单字符串或可解析字符串常量
- **THEN** 路径解析得到对应字符串并按相同规则规范化

#### Scenario: 空数组与不可解析值
- **WHEN** 注解无路径、空数组或第一项无法解析
- **THEN** 使用可用别名或空路径降级，不抛异常、不将源码表达式当作URL

#### Scenario: 保留末尾斜杠
- **WHEN** Feign 前缀为 `/gateway/`、类路径为 `/api/`、方法路径为 `/users/`
- **THEN** 文档和受支持的 HTTP 草稿均使用 `/gateway/api/users/`
- **AND** 方法无路径时保留 `/gateway/api/`，显式根路径 `/` 不被吞掉

### Requirement: 方法映射未限定动作时继承类级 HTTP 方法

文档 SHALL 优先使用方法级动作，再取类级 RequestMapping 的动作。支持的单动作映射与草稿结果一致。文档保留多值首项和未限定 GET 展示，HTTP 多值、冲突及无限定仍拒绝生成。

#### Scenario: 类上声明 POST
- **WHEN** 类上声明 `@RequestMapping(method=RequestMethod.POST)`，方法仅声明 `@RequestMapping("/save")`
- **THEN** DocView、Markdown 和 HTTP 草稿都使用 POST 和 `/save`

#### Scenario: 方法有独立限制或映射含歧义
- **WHEN** 方法显式使用 GetMapping，或 RequestMapping 指定多个动作
- **THEN** 文档使用 GET 或动作首项，类级动作不覆盖方法
- **AND** 草稿拒绝多动作和相互冲突的动作
