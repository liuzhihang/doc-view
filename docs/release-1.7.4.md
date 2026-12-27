# Doc View 1.7.4 发布验收

本版支持刷新预览、搜索和审阅项目文档、保护未保存的输出、查看批量上传回执。完整变化见[更新日志](../CHANGELOG.md#174---2026-12-27)。

## 升级前

- 最低平台为 IntelliJ IDEA Ultimate `IU-263.7307.200`。插件使用 Java 25，安装、更新、停用或卸载后需要重启 IDE。更高 build 尚未验证。
- YApi 的 Dubbo 路径和语雀的文档标识规则有变化。首次重传可能创建新目标，旧记录会保留。批量上传前请先核对目标，状态为待核对的条目需先查看远端。详见[平台集成](user-guide/integrations.md)。
- 审阅中的筛选只改变显示范围。确认更新会处理全部项目文档，移出索引的旧页面仍保留在磁盘。

## 构建与兼容性

使用 Gradle 9.5.0、IntelliJ Platform Gradle Plugin 2.17.0 和 JBR 25.0.4.1。复验命令如下。

```sh
./gradlew --offline --console=plain --no-parallel --no-configuration-cache --no-build-cache --max-workers=2 --rerun-tasks test verifyPluginProjectConfiguration buildPlugin verifyPlugin
OPENSPEC_TELEMETRY=0 openspec validate --all --strict
git diff --check
```

- 18 个可执行任务实际运行，三个搜索选项任务按配置跳过。JUnit 的 119 个套件共 813 项通过，0 失败、0 错误、0 跳过。配置检查和打包通过。
- Plugin Verifier 1.411 对上述 build 判定 Compatible。16 处实验性 API 使用与修复前相同。测试编译的既有弃用告警和 Gradle 10 迁移提示仍在。
- `Doc.View-1.7.4.zip` 大小为 1,130,823 字节，SHA-256 为 `ff0aa70b7d66ccc762fc4e01cec0e0e392adc7614300b7c462348d9189974e96`。唯一主 JAR 的 SHA-256 为 `15d699ea4998cb70500ee5cfe0568c0436c5a908cfc8a83ad8520bbb79e27bb8`。492 个类均为 major 69。核对了插件版本、依赖、更新说明、欢迎页、内置 Skill 和 MCP 工具契约。两种语言的 717 个资源键一致。
- 本次归档 24 项变更。32 份长期规范全部通过严格校验。

## 原生验收

在 macOS Apple Silicon 的隔离 IDEA 实例中使用虚构 Java 项目，限制网络访问为本机回环。各轮均从 ZIP 安装，并对比包内变更。

- [目录、项目文档与导出](../openspec/changes/archive/2026-12-27-refresh-catalog-action-context/verification.md)使用 Spring、Feign 和 XML 声明的 Dubbo 服务。首次生成 4 项接口、10 个文件。搜索、源码对比、辅助功能返回目录后首次导出、取消、确认写入均按预期工作。修改一条路由后，审阅列出 1 项，重新检查保留 JSON 视图和选择。关闭没有写入，确认后更新 4 个文件。
- 三个平台均使用本机模拟服务和虚构配置。YApi 的 4 次保存成功，通知可重开逐项结果。ShowDoc 首轮 3 项成功、1 项明确失败，筛选和重试后只新增 1 次请求。语雀首次创建 4 页，再次上传更新 4 页。
- [最终包的 HTTP 草稿复验](../openspec/changes/archive/2026-12-27-defer-http-draft-source-validation/verification.md)覆盖重启恢复、行标记预览、刷新和辅助功能生成。改动路由后新草稿采用新路径，保留旧草稿。最终实例日志没有写入上下文异常。
- 目录、审阅、导出和平台模拟在上一个候选实测。最终 ZIP 与该候选仅 HTTP 生成服务相关类和插件更新说明有差异。最终包重新执行全量自动测试和上述 HTTP 原生操作。参数写回、模板和双语界面的分项结果保留在[变更记录](roadmap.md)，未逐项在最终 ZIP 重跑。

## 验证边界与回退

本轮未使用真实平台账号，未在 Windows、Linux、其他 IDE build 或所有主题及窗口组合上重新进行原生验收。若出现文档误写、上传目标错误或 IDE 兼容性回归，请先停用受影响操作，保留本地文件及复现步骤，安装 [GitHub v1.7.3](https://github.com/liuzhihang/doc-view/releases/tag/v1.7.3) 或 [Marketplace 1.7.3](https://plugins.jetbrains.com/plugin/15305-doc-view/versions/stable/1235843) 后重启。上一版提交为 `6813f5f`。回退插件不会撤销已写入的文件或平台更新。
