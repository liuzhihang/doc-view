# Proposal

## Why

在原生 IDEA 通过辅助功能点击预览中的生成 HTTP 草稿，草稿出现时 IDE 同时记录写入上下文错误。原因是生成入口主动同步了 Java 编辑文档。

## What Changes

- 生成时沿用现有后台读取，在文档与 PSI 同步后校验本次选中的方法。入口不再强制提交编辑器文档。
- 保持未保存源码可用、单个在途任务、过期结果丢弃、用户原有草稿保护和只生成不发送。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `http-request-generation` 明确辅助功能触发和未保存源码下的草稿生成行为。

## Impact

影响 HTTP 请求生成服务和生命周期测试，无新增依赖、设置或请求格式。自动化验证辅以独立 IDEA 日志和实际草稿检查。
