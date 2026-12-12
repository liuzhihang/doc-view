# Tasks

## 1. 目标与发布保护

- [x] 1.1 为业务标题与文件名消歧补充失败测试，修改单篇、合并与分文件命名，运行 `./gradlew test --offline --no-build-cache --tests '*BatchExportBackgroundTest' --tests '*DocViewServiceDuplicateNameCompatibilityTest' --tests '*PreviewLifecycleTest'` 核实正文、顺序和重排。
- [x] 1.2 完成后台目标预检、覆盖许可、发布与结果统计，运行 `./gradlew test --offline --no-build-cache --tests '*BatchExportOverwriteTest'` 验证未批准、替换、路径冲突与部分取消。
- [x] 1.3 接入统一目录、清单确认和结果反馈，同步指南与更新记录。用 `git diff --check HEAD` 和 `openspec validate protect-markdown-export-targets --strict` 核对。

- [x] 1.4 运行 `./gradlew test --offline --no-build-cache --tests '*BatchExportOverwriteTest' --tests '*BatchExportBackgroundTest'` 验证权限、写入后复核、取消反馈与抢占时保留外部内容。

## 2. 集成验收

- [x] 2.1 在隔离 IDEA 检查选择目录、合并、重名、拒绝覆盖保留预览、结果明细和打开目录。运行 `./gradlew test buildPlugin verifyPlugin --offline --no-build-cache` 并记录覆盖范围。
