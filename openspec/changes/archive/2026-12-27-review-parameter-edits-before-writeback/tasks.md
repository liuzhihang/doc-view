# Tasks

## 1. 源码写回

- [x] 1.1 先复现多个 Swagger 2 字段漏写、注解成员损失、无效目标与注释改写问题。完成逐字段处理、可预检的拒绝和 Undo/Redo，运行 `./gradlew --offline test --tests '*ParameterWritebackTest' --tests '*OpenApi3SchemaRequiredModeTest'` 并记录红绿结果。
- [x] 1.2 用 `ParameterWritebackTest` 复现同一声明多字段和必填规则冲突，验证只读与整批拒绝，不改变原有 Schema 规则。
- [x] 1.3 清理已无调用方的 `WriterService` 及注册，通过源码搜索、构建包内容、插件验证和整批撤销用例核对。
- [x] 1.4 用 Java 25 的真实 PSI 验证首行星号、三斜线正文、保留风格与必填切换，重跑 ParameterWritebackTest 和 Javadoc 生成回归。

## 2. 编辑器交互

- [x] 2.1 先测真实只读结构、共享字段与还原，再实现修改集合、定位和标记。用 `./gradlew --offline test --tests '*ParamTreeTableViewTest'` 验证。
- [x] 2.2 加入实体名、关闭、修改数量与就地操作，检查来源文件版本、键盘提交与保留草稿。通过 `./gradlew --offline test --tests '*ParamDocEditorPresentationTest' --tests '*ParamDocMarkdownCopyTest'` 验证。
- [x] 2.3 加载中断可重试，空结果和 JSON/Markdown 复制竞态得到处理。用 `./gradlew --offline test --tests '*ParamDoc*Test' --tests '*PluginLocalizationTest'` 验证消息、关闭和迟到回调。
- [x] 2.4 同步用户指南、更新日志和中英文说明，核对链接与消息键并执行 `git diff --check HEAD`。
- [x] 2.5 先复现普通字段词间空格丢失和多行输入区域过小，再修复并运行 `./gradlew --offline test --tests '*ParameterWritebackTest' --tests '*ParamTreeTableViewTest' --tests '*ParamDocMarkdownCopyTest'`，回到隔离 IDEA 验证真实输入。
- [x] 2.6 使用真实跨文件注解常量修改和 `ParamDocMarkdownCopyTest` 验证有效描述变化时保留草稿，不覆盖原表达式。
- [x] 2.7 在多行编辑中核对焦点边框及底部空间，运行 `ParamTreeTableViewTest` 并检查实际深浅主题。
- [x] 2.8 复现辅助功能点击写回时的 TransactionGuard 错误。用 `ParamDocMarkdownCopyTest` 验证非模态写回、等待期间编辑、关闭与源码变化，再用相同原生入口检查日志、写回内容与撤销。
- [x] 2.9 复现简体中文界面无法搜索“参数编辑”，用 `PluginLocalizationTest` 核对名称和说明，原生检查中文关键词、英文原名和实际打开结果。

## 3. 集成验证

- [x] 3.1 在隔离 IDEA IU 263.7307.200 使用虚构工程验证参数表，记录中英文、集合只读、草稿核对和写回/Undo 的实际覆盖。
- [x] 3.2 运行 `./gradlew --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks test verifyPluginProjectConfiguration buildPlugin verifyPlugin`、`OPENSPEC_TELEMETRY=0 openspec validate --all --strict` 和 `git diff --check HEAD`，回读测试数、开发包、Verifier 及未验证项。
