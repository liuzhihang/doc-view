# Doc View Skill 离线安装

## Why

当前设置页在检查、安装、更新和恢复前要求特定 macOS 架构和精确的 Codex CLI build。客户端升级后即使已有待恢复事务也会被拦截，首次安装和更新还会受到 GitHub 匿名 API 限流影响。

## What Changes

- 从插件 JAR 内置的 `skills/doc-view/SKILL.md` 检查、安装和更新 Skill，显示当前插件随附的版本。恢复操作先处理本地事务记录。
- 在 macOS、Windows、Linux 上提供项目和全局安装。默认写入各范围的 `.agents/skills/doc-view`，并提供 Claude Code 的 `.claude/skills/doc-view` 及 Antigravity 的全局 `.gemini/config/skills/doc-view` 预设。
- 将 Codex CLI 版本和 `skills/list` 探测改为可选诊断；缺失、探测失败或未发现只影响诊断结果。
- 沿用安装记录、文件摘要、并发写锁和恢复日志，识别干净的旧安装并保护用户修改。

## Capabilities

### New Capabilities

### Modified Capabilities

- `doc-view-client-skill` — 更新客户端准入、内置来源、多范围安装、可选诊断和恢复的设置页契约。

## Impact

改动集中在 MCP / AI 设置页、Java Skill 安装服务、Gradle 资源打包、相关回归和使用说明。既有 MCP 工具与文档快照语义继续适用。通过文件事务测试、JAR 资源读回、IU `263.7307.200` Verifier 及隔离 IDEA 配置中的项目和全局操作验收。
