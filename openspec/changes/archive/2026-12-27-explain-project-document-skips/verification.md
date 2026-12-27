## 2026-12-13 跳过明细聚焦验证

- 在独立非 Git 副本 `/private/tmp/doc-view-finish.1o2uVIIC/skip` 用 JBR 25 运行 `./gradlew --offline --no-parallel --no-configuration-cache --no-build-cache --max-workers=2 test --tests '*ProjectDocumentSnapshot*Test' --tests '*ProjectDocumentSkipsTest' --tests '*ProjectDocumentReviewTest' --tests '*ProjectDocumentSkipsDialogTest'`。
- 实现前 `red.log` 在测试编译环节因缺少明细类型和访问器失败，未执行用例。首次运行测试后发现复用的 light project 仍索引前例已清理的源文件，刷新整个源码根又会影响文档提交状态。最终以添加单独候选前后的计数和明细变化验证，未引入全局刷新。
- `green4.log` 显示 test 实际执行并成功。核对 XML 共 6 套件 24 项，0 失败、错误和跳过。其中快照 13 项、审查 7 项、明细数据 2 项、只读文本组件 2 项。覆盖真实非本地 PSI 候选、未启用普通接口、取消、总数与截断、路径和控制字符保护、无页面审查及文本展示。参数和身份异常用合成明细验证显示，未构造全部无效 PSI。
- 隔离测试只带明细相关改动，未覆盖并发中的其他改动、入口联调、全量及原生 IDE 验证。

## 2026-12-13 入口联调与原生验收

- 联调中先复现审阅及结果通知缺少跳过入口，再接入同一次扫描的只读样本。空项目提示、零跳过隐藏、非零显示、项目释放及明细限制由组件和动作测试覆盖。
- 中文浅色项目含一个项目根外的源码候选。首次生成、已有变更及更新后无变更的审阅均可点击“已跳过 1 项”。点开显示模块、类、方法和源码位置原因，未显示本地绝对路径。Esc 回到原清单，已选行不变。成功通知入口显示同一条记录。
- 英文深色虚构项目首轮 3 个接口、0 跳过。原生清单和成功通知均无跳过链接。只读审阅关闭后没有创建输出目录，随后显式生成的 8 个输出和 1 个锁文件已单独核对。
- 全量验证共 807 项，详见[本轮集成基线](../2026-12-27-resume-project-change-review/verification.md#集成基线)。未在原生窗口造出全部非法 PSI 或一百项以上的样本。
