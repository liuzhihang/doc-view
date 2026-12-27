# Tasks

## 1. 审阅过程

- [x] 1.1 先用真实清单验证重新检查时的筛选、重载、视图和无结果，再实现单次状态传递。运行 `./gradlew --offline test --tests '*ProjectDocumentReviewDialogTest'`。
- [x] 1.2 覆盖相对路径、多个冲突、符号链接、超限和缺失文件，再实现安全定位。运行 `./gradlew --offline test --tests '*ProjectDocumentConflict*Test' --tests '*ProjectDocumentIndexServiceTest'`。
- [x] 1.3 接入直接更新、确认更新、差异失败和双语通知，核对只读、取消及生命周期。运行 `./gradlew --offline test --tests '*ProjectDocumentReview*Test' --tests '*ProjectDocumentExportActionTest' --tests '*PluginLocalizationTest'`。
- [x] 1.4 修复中文原生核验时发现的“接口字段（JSON）”截断。用 `ProjectDocumentReviewDialogTest` 和中英文原生窗口核对控件留宽与实际渲染。
- [x] 1.5 修复原生差异区长路径截断及链接命中问题。用 `ProjectDocumentReviewDialogTest` 验证只读换行和禁止更新，用独立 IDEA 复测长路径、键盘及实际打开。
- [x] 1.6 用 `ProjectDocumentExportActionTest` 和隔离 IDEA 核对已有编辑器缓存与磁盘不同的情况。只刷新无草稿的目标，未保存编辑必须保留。

## 2. 验收

- [x] 2.1 更新指南、架构、更新日志，运行 `git diff --check HEAD` 和 `OPENSPEC_TELEMETRY=0 openspec validate --all --strict`，核验相关链接和中英文键。
- [x] 2.2 在独立配置的 IU 263.7307.200 和虚构项目中操作重新检查、路径提示、显式打开和恢复，记录实际结果与未覆盖项。
- [x] 2.3 运行 `./gradlew --offline --no-configuration-cache --no-parallel --no-build-cache --rerun-tasks test verifyPluginProjectConfiguration buildPlugin verifyPlugin`，核对真实测试数、安装包和兼容性。
