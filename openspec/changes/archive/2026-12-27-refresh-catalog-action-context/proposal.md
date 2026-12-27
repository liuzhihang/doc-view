# Proposal

## Why

从项目文档搜索返回有接口的目录后，使用辅助功能立即导出全部 Markdown，首次操作会提示没有文档。IDEA 向这次操作提供的上下文仍缺少目录根和工具栏，再次操作才恢复。

## What Changes

- 切换目录和搜索页、刷新出新目录后，下一个操作立即使用可见视图的数据。
- 保留搜索页对隐藏目录的隔离、空目录提示、上传确认和导出文件保护。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `project-document-library-ui` 在无额外键鼠事件的情况下也立即更新工具栏操作上下文。

## Impact

只改工具窗口视图状态通知与对应测试。用真实平台动作上下文、完整测试、Verifier 及独立 IDEA 的首次导出验证。不改变生成结果、设置、上传目标、平台基线或依赖。
