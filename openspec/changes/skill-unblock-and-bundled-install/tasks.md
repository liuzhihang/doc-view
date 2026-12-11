# Tasks

## 1. 本地安装与事务

- [x] 1.1 将仓库 Skill 打包到插件 JAR；用 BundledSkillPackageTest 验证资源、字节和工具契约摘要，记录修改前失败。
- [x] 1.2 安装、更新和恢复只使用本地资源与文件状态，采用原有文件事务；用 CodexSkillInstallServiceTest 和 SkillInstallTransactionTest 验证项目与全局、旧记录、业务冲突、取消和恢复。
- [x] 1.3 增加固定的 Claude Code 和 Antigravity 安装预设；用 CodexSkillTargetTest 和 SkillInstallMetadataTest 验证各目标的隔离、链接保护与记录读回。

## 2. 设置页与客户端诊断

- [x] 2.1 拆分设置页的本地操作与可选 Codex 探测；用 CodexSkillSettingsTest、CodexSkillAutoCheckTest 和 CodexClientProbeTest 验证动作可用性、状态提示、双语和面板关闭取消。
- [x] 2.2 更新 MCP 使用指南和 CHANGELOG，核对路径、版本、文档链接与诊断提示。

## 3. 集成验证

- [x] 3.1 执行 `openspec validate skill-unblock-and-bundled-install --strict`、`git diff --check` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --no-build-cache --no-parallel`，从最终 JAR 读回打包资源。
- [ ] 3.2 在隔离 IDEA IU `263.7307.200` 使用真实 Codex `0.171.0+` 验证双范围诊断和安装、更新、恢复；在查找不到 Codex 且网络不可达的隔离实例重复双范围文件操作，记录零 Skill 网络请求及文件读回。
- [ ] 3.3 核对 Windows、Linux 本地路径及文件操作；记录实测平台、客户端原生发现覆盖和未覆盖项。
