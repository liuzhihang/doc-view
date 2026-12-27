# Tasks

## 1. 实现与回归

- [x] 1.1 增加同名与重载回归并更新节点展示，验证计数、路径、搜索、刷新及无映射回退，运行 `./gradlew test --tests '*ApiTreeNavigationTest' --offline --no-build-cache` 并确认实际执行。
- [x] 1.2 同步用户指南和 CHANGELOG 中的模块计数和同名提示，运行 `git diff --check HEAD` 并检查本地链接。
- [x] 1.3 用 `./gradlew test --tests '*ApiTreeRefreshTest' --offline --no-build-cache` 核对选区文字、取消选中与目录释放，在原生主题下复查。

## 2. 集成验收

- [x] 2.1 在隔离 IDEA 展开目录，核对同名类、重载的区分和键盘浏览，把实际覆盖与未覆盖项写入 verification.md。
- [x] 2.2 运行 `openspec validate --all --strict` 及 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks`，核对测试计数和目标平台 API 报告。
