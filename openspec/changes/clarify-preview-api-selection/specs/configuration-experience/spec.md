## ADDED Requirements

### Requirement: 固定模板示例与字段表一致

模板设置 SHALL 使用与界面语言相符的虚构示例，正文请求和响应 JSON 的层级、字段和值类型分别对应各自的字段表，不改变真实接口文档生成或用户已保存的模板。

#### Scenario: 预览 Spring 与 Dubbo 更新用户
- **WHEN** 用户在中英文环境分别用 Spring、Dubbo 模板预览固定示例
- **THEN** Spring 显示 PUT /api/demo/users/{userId}，Dubbo 显示 updateUser，固定说明文字使用当前语言
- **AND** 请求体含 user.displayName 字符串和 user.active 布尔值，响应体含 user.userId 数字和 user.displayName 字符串，与各自参数表逐项对应
- **AND** 完成提示说明静态标题沿用当前模板，界面语言不改写模板原文
- **AND** 切换预览不会读取项目源码、平台凭据或外部服务，也不写入当前草稿或已保存的模板
