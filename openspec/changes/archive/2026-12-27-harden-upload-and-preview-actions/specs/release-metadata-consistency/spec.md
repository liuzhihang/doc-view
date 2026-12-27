## ADDED Requirements

### Requirement: 开发包可辨识且带本轮更新摘要

开发构建 SHALL 使用独立 SNAPSHOT 版本，提供当期未发布内容，保持既有平台最低版本和正式构建更新说明规则。

#### Scenario: 下一版开发 ZIP
- **WHEN** 构建 1.7.4-SNAPSHOT
- **THEN** 插件与构建资源显示同一版本，更新说明涵盖本轮变化，随包中英文更新摘要与现有能力相符
- **AND** 不改变平台、Java、依赖，不生成正式发布记录或推送版本
