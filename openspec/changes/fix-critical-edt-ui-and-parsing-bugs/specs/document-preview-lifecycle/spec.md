## ADDED Requirements

### Requirement: 同名和重载 API 预览独立选择

预览 SHALL 保留同名与重载条目，按选中行显示对应文档。调整中的选区 SHALL 等待最终事件。源码预览由编辑器自身处理滚动。

#### Scenario: 同样展示名的两条文档
- **WHEN** 类下两个 API 产生相同标题且用户选择第二条
- **THEN** 两项均可见，第二条选中后只渲染对应文档一次
