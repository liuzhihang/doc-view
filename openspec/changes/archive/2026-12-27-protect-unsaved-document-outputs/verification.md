# 验证记录

2026-12-13，在本轮独立非 Git 源码副本、JBR 25、IU 263.7307.200 下运行。基线测试先校正临时目录 VFS 访问和源码提交到 PSI 的条件，随后 11 项中有 5 项行为失败。旧实现对单篇未保存文件仍要求覆盖确认，批量确认时和写入后出现的草稿未被拦截，直接生成未报告冲突，最终索引替换前出现草稿也没有报告部分完成。

```shell
./gradlew --offline --no-parallel --no-configuration-cache --no-build-cache --max-workers=2 test \
  --tests '*UnsavedExportOutputTest' --tests '*ProjectDocumentReviewLifecycleTest' \
  --tests '*BatchExportOverwriteTest' --tests '*ProjectDocumentExporterTest' \
  --tests '*ProjectDocumentGenerationLifecycleTest' --tests '*PluginLocalizationTest' \
  --tests '*DocViewMcpToolContractTest' --tests '*DocViewMcpLifecycleTest' --tests '*ProjectDocumentReviewTest'
```

修复后按此命令实跑，回读 9 组 XML 共 79 项，失败、错误和跳过均为 0。测试覆盖选中目录别名、从别名打开文件、未保存输入、无关草稿、直接生成中未变的页面、确认前后新草稿及最后移动前已写入的子集。MCP 执行器冲突返回相对于文档库的 `apis/…`，项目发布异常携带项目相对路径 `docs/doc-view/apis/…`。执行器测试检查不泄露编辑内容。变更的严格校验和局部差异检查通过。

本次为隔离回归。未执行 GUI、真实 MCP 客户端或全量验证，不承诺未观察到的并发编辑与文件替换之间存在跨系统原子性。

## 2026-12-13 集成验收

- 中文虚构项目中，取消普通导出的目录选择会返回原预览。目标只有编辑器内存在测试草稿时，导出通知明确停止，明细为已导出 0、失败 1、未执行 0，并给出目标文件名。取消、冲突前后 3 份输出的摘要、修改时间和文件标识全部一致。回到目标可见草稿。清除测试草稿并明确确认覆盖后只改动所列的一个文件。
- 项目索引有草稿时，直接生成被阻止。通知返回原编辑器且保留草稿，输出目录 11 个文件的摘要、修改时间、文件标识不变。两个索引同时冲突可选择原件。没有草稿时普通文档与项目文档可以正常更新。
- 第四份原生候选中，项目更新已成功，磁盘含新方法，原索引编辑器仍暂时显示旧方法。单跑两次生成的用例未能稳定重现时延。普通写入器的文件测试则复现磁盘已为 `second`、缓存仍为 `disk`。补充文件级刷新，仅核对实际写入且已经缓存的目标，略过未保存编辑。测试覆盖不同文件和在替换后才出现的草稿。
- 组合回归初次报告跳过数为 2。诊断显示前一测试的两个虚构类已从磁盘删除，轻量项目仍能从 VFS 发现。测试夹具在清理时仅同步本例创建并删除的文件。未修改跳过计数或降低断言。原 5 组 39 项重跑全部通过。
- 最终原生候选中，成功通知与原索引编辑器同时显示更新后的结果，6 个实际变化与通知一致。再次覆盖普通 Markdown 后原标签页可见 `/v3/customers/{id}`，其余输出文件不变。

最终全量验证见[本轮集成基线](../2026-12-27-resume-project-change-review/verification.md#集成基线)。保留最后一次检查与磁盘替换之间的并发限制。未调用真实外部客户端。
