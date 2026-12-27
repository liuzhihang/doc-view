# Tasks

## 1. 实现与回归

- [x] 1.1 增加项目文件夹具并实现标题扩展，验证紧凑标题、重载、长名称和拒绝无效标记，运行 `./gradlew test --tests '*ProjectDocumentTabTitleProviderTest' --offline --no-build-cache` 并确认实际执行。
- [x] 1.2 同步用户指南和 CHANGELOG 中的标签规则、扩展边界与实际文件名，运行 `git diff --check HEAD` 并检查本地链接。

## 2. 集成验收

- [x] 2.1 在隔离 IDEA 打开同名、长名与普通页面，核对标签和生成文件哈希，把实际覆盖与未覆盖项写入 verification.md。
- [x] 2.2 运行 `openspec validate --all --strict` 及 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks`，核对测试计数和目标平台 API 报告。
