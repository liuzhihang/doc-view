# Tasks

## 1. 实现与定向验证

- [x] 1.1 增加整类目录、固定选择、加载与渲染终态的失败用例，核对原有行为。运行 `./gradlew test --tests '*PreviewLifecycleTest' --tests '*PopupMouseOutPolicyTest' --offline --no-build-cache` 并定位失败。
- [x] 1.2 调整目录定位、上传子菜单、关闭与重试操作。重跑 `./gradlew test --tests '*PreviewLifecycleTest' --tests '*PopupMouseOutPolicyTest' --offline --no-build-cache` 并确认通过。
- [x] 1.3 更新预览使用指南及 CHANGELOG，核对相对链接并运行 `git diff --check HEAD`。
- [x] 1.4 为模板语法错误增加失败回归，用 `PreviewLifecycleTest` 和 `TemplateSettingsLifecycleTest` 验证行列反馈、框架和插入点定位、取消不改设置、修正后恢复正文。同步指南和 CHANGELOG。
- [x] 1.5 在隔离工程使用无效模板实测提示、进入对应模板、取消、确认后重试和不重复弹出原始错误，检查原有选择和文档不受影响。
- [x] 1.6 用 `PreviewLifecycleTest` 检查窄栏布局和辅助功能子项。在隔离 IDEA 中确认修正后恢复操作从辅助功能树移除。

## 2. 集成验收

- [x] 2.1 在隔离 IDEA 中核对类预览直接导航、取消上传选择和关闭，保持单方法入口。在 verification.md 区分自动与原生覆盖。
- [x] 2.2 运行 `openspec validate --all --strict` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks`，核对测试和目标 IDE 的 Verifier 结果。
