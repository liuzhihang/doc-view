## 1. 路由与请求头

- [x] 1.1 先复现再统一 Spring、Feign 映射与请求头，更新用户指南，运行 `./gradlew test --tests '*SpringRouteSelectionTest' --tests '*SpringMarkdownContractTest' --tests '*HttpRequestGenerationContractTest'` 比较 DocView、Markdown 和草稿。

## 2. 上传身份与确认

- [x] 2.1 为语雀区分 HTTP 路由和 Dubbo 重载，验证模拟服务创建、更新、冲突零请求及查询失败，更新平台指南，运行 `./gradlew test --tests '*DocViewUploadServiceTest' --tests '*PlatformUploadTransportTest'`。
- [x] 2.2 统一多篇上传确认并标明全项目范围，验证确认、取消、单项、双语和后台操作，更新操作指南和 CHANGELOG，运行 `./gradlew test --tests '*Upload*Test' --tests '*DocViewActionLayoutTest' --tests '*Localization*Test'`。

## 3. 联合验证

- [x] 3.1 执行 `openspec validate --all --strict`、`git diff --check`、`./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --no-build-cache --no-configuration-cache --no-parallel --offline`，核实 XML、兼容性和产物。
- [x] 3.2 在隔离 IDEA IU 263.7307.200 以虚构项目和本机回环服务检查全项目上传提示、取消零请求及确认后读回，记录真实环境和未覆盖项。
