# Doc View 1.7.3 发布验收

本版包含 `skill-unblock-and-bundled-install` 和 `fix-critical-edt-ui-and-parsing-bugs`。用户可见变化见[更新日志](../CHANGELOG.md)。

## 构建与兼容性

- 最低 IntelliJ IDEA Ultimate build 为 `263.7307.200`，生产字节码为 Java 25（major 69）。安装、更新或停用后需重启 IDEA。
- Gradle 9.5.0 / IntelliJ Platform Gradle Plugin 2.17.0 / JBR 25.0.4.1 下实际执行 18 个任务。102 个测试套件的 588 项测试全部通过，0 失败、0 错误、0 跳过。项目配置检查和打包通过。
- Plugin Verifier 1.411 对 IDEA IU `263.7307.200` 判定 Compatible，保留基线既有的 16 项 Experimental API 使用。测试编译的既有弃用告警及 Gradle 10 迁移提示仍需在后续工程迭代清理。
- 正式 ZIP 为 `Doc.View-1.7.3.zip`，937,528 bytes，SHA-256 为 `f996a85576fb5495dd1d9857596edd7e53bb949f22f5de92441ffc6301bec500`。包内唯一主 JAR 的 SHA-256 为 `63d92a2710cb4711a665263ba0ba4cc1958ebe5b34705e2b5812aa053623e6c6`，含 418 个 major 69 类。内置 Skill 与 MCP 工具契约均从 JAR 读回并校验。

```sh
./gradlew buildPlugin verifyPluginProjectConfiguration test verifyPlugin --rerun-tasks --no-build-cache --no-parallel --no-configuration-cache --offline --no-daemon
```

## 原生验收

- 使用准确的发行 ZIP，在独立的 macOS IDEA IU `263.7307.200` 上验证项目与全局 Skill 的离线安装、进程重启后的恢复及更新。分别运行真实 Codex CLI `0.172.0` 和无 Codex 实例。真实 CLI 在两个范围报告发现实际目标，安装文件和 metadata 均完成读回。
- Ubuntu 24.04 x64 与 Windows Server 2025 x64 各通过 30 项 Skill 文件和客户端验证。两台均使用官方 Codex `0.172.0` 验证双范围发现、安装和更新，并分别通过 6 个子 JVM 中断恢复场景。 [跨平台验收报告](https://github.com/liuzhihang/doc-view/actions/runs/48855511803)
- 平台卡片在现有 Settings 窗口内导航，Spring 同名重载能够分别预览。North 和 South 同时打开，预览和回环 YApi 请求保留各自的 DTO；从含 3,002 个端点的 North 目录取消后台准备后，模拟服务收到 0 个新请求。
- Claude Code、Antigravity 等客户端的预设目录有自动化检查，其真实客户端发现与 Cursor、Windsurf 的原生发现均未在本版执行。平台上传使用本机模拟服务，真实平台账号及线上接口无实测。Verifier 与原生 IDEA 结果适用于上列精确 build。

实测细节见 [Change 1 验证记录](../openspec/changes/archive/2026-12-12-skill-unblock-and-bundled-install/verification.md)和 [Change 2 验证记录](../openspec/changes/archive/2026-12-12-fix-critical-edt-ui-and-parsing-bugs/verification.md)。

如需回退，可安装 [GitHub v1.7.2](https://github.com/liuzhihang/doc-view/releases/tag/v1.7.2) 或 [Marketplace 1.7.2](https://plugins.jetbrains.com/plugin/15305-doc-view/versions/stable/1225101)，并重启 IDEA。
