# Tasks

## 1. 先复现

- [x] 1.1 用 Java fixture 与平台替身验证既有错误和预览副作用。运行 `./gradlew --offline test --tests '*UploadWorkflowTest' --tests '*PreviewWorkflowTest'` 并记录失败。

## 2. 实现和局部验证

- [x] 2.1 完成 YApi 绑定、Dubbo 及三平台冲突预检。运行 `./gradlew --offline test --tests '*UploadWorkflowTest' --tests '*CollectionDependencyContractTest'`。
- [x] 2.2 实现结果分类、汇总和显式重试。运行 `./gradlew --offline test --tests '*Upload*Test' --tests '*PluginLocalizationTest'`。通过本机 HTTP 假服务验证传输与脱敏。
- [x] 2.3 调整编辑器上下文和预览操作。运行 `./gradlew --offline test --tests '*Preview*Test' --tests '*PopupMouseOutPolicyTest' --tests '*AbstractUploadActionLifecycleTest'`。
- [x] 2.4 更新开发版本、双语更新概述、指南及 CHANGELOG。用 `./gradlew --offline buildPlugin` 读回 ZIP、版本和说明。
- [x] 2.5 在 `./gradlew --offline test --tests '*Upload*Test' --tests '*Credential*Test' --tests '*OpenApi3ParameterMetadataTest'` 核实同址凭据变更、传输字段、重名与业务拒绝，记录复核结果。
- [x] 2.6 针对原生目录选择后焦点落到源码的问题，核对预览与注册动作，并在固定及未固定时验证取消后的选择、键盘和滚动位置。
- [x] 2.7 复测固定与未固定预览中取消批量上传后的焦点、选项、零写入和混合结果提示，执行 `./gradlew test --offline --tests '*Preview*Test' --tests '*Upload*Test' --tests '*PluginLocalizationTest'`。

## 3. 回归

- [x] 3.1 在隔离 IDEA IU 263.7307.200 核对预览定位、HTTP、导出取消与本机模拟批次界面。记录实际覆盖及未覆盖项。
- [x] 3.2 运行 `./gradlew --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks test verifyPluginProjectConfiguration buildPlugin verifyPlugin`，`OPENSPEC_TELEMETRY=0 openspec validate --all --strict` 和 `git diff --check HEAD`，核实测试数及产物。
