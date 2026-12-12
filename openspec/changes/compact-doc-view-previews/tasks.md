# Tasks

## 1. 实现与回归

- [x] 1.1 增加渲染回归并在共用预览入口收紧版式，核对层级、长文本、表格和 JSON 代码，运行 `./gradlew test --tests '*MarkdownCodeHighlightTest' --offline --no-build-cache` 并确认实际执行。
- [x] 1.2 同步用户指南和 CHANGELOG 中的预览作用范围，运行 `git diff --check HEAD` 并检查本地链接。
- [x] 1.3 在 `MarkdownCodeHighlightTest` 复核正文内边距，并用原生弹窗检查首行无贴边。

## 2. 集成验收

- [x] 2.1 在隔离 IDEA 中核对模板样例预览及接口预览的文字、表格与代码，把实际覆盖与未覆盖项写入 verification.md。
- [x] 2.2 运行 `openspec validate --all --strict` 及 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks`，核对测试计数和目标平台 API 报告。
