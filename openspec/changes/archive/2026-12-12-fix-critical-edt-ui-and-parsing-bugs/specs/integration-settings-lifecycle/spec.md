## ADDED Requirements

### Requirement: 集成导航复用当前设置窗口

集成入口 SHALL 通过当前 Settings 上下文按平台 ID 切换页面。

#### Scenario: 选择 YApi、ShowDoc 或 YuQue
- **WHEN** 用户在 Platform Integrations 点击平台入口
- **THEN** 当前设置窗口选择对应页面，避免叠加模态窗口
