## ADDED Requirements

### Requirement: 上传在可取消后台准备并使用独立上下文

目录和工具窗口上传 SHALL 在后台读访问内准备文档，并在网络阶段释放读锁。每次使用触发时的选中项目与条目，取消或项目关闭时停止后续上传。

#### Scenario: 取消批量准备
- **WHEN** 用户触发目录上传并在后台准备完成前取消
- **THEN** 停止本次操作并保留其他项目的动作状态

### Requirement: YApi Schema 独立于 PSI 和缓存命中

YApi 序列化 SHALL 从 DTO 值读取嵌套对象、数组和标量类型。相同文档的冷生成和缓存命中产生等价 JSON Schema。

#### Scenario: 已缓存的嵌套请求
- **WHEN** 请求 DTO 包含嵌套对象且生成命中缓存
- **THEN** 上传在后台无 PSI 读锁时能构造等价的嵌套 Schema
