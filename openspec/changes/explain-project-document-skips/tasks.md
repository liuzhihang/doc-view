# Tasks

## 1. 快照与呈现

- [x] 1.1 先测后改，按既有计数点生成不可变明细并传给审查，验证过滤范围、计数、上限、原因、路径安全与取消。执行 `./gradlew test --tests '*ProjectDocumentSnapshot*Test' --tests '*ProjectDocumentSkipsTest' --tests '*ProjectDocumentReviewTest'`。
- [x] 1.2 增加中英文只读明细对话框，验证纯文本位置、原因、总数与截断提示。执行 `./gradlew test --tests '*ProjectDocumentSkipsDialogTest'`。

## 2. 入口和说明

- [x] 2.1 变更审查的跳过数量可点击，验证有跳过和无跳过两种显示及只读关闭返回。
- [x] 2.2 项目文档成功通知按需提供“查看跳过项”，验证空索引、普通生成、零跳过和项目关闭的行为；同步用户指南和 CHANGELOG 并核对说明。

## 3. 集成

- [x] 3.1 执行 `openspec validate explain-project-document-skips --strict` 与 `./gradlew test`，核对全量结果和原生双入口交互，记录实测范围与未覆盖项。
