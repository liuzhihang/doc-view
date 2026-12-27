# Tasks

## 1. HTTP 草稿

- [x] 1.1 在原代码验证未同步路径、连续触发和移除映射场景。更新生成服务和日志后运行 `./gradlew test --tests '*HttpRequest*' --tests '*PreviewLifecycleTest' --rerun-tasks`。
- [x] 1.2 在已安装正式包的独立 IDEA 通过行标记打开预览、刷新和生成草稿，检查请求内容和本次日志。

## 2. 验收

- [x] 2.1 执行 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --no-build-cache`、`openspec validate --all --strict` 和 `git diff --check`，核对正式包。
