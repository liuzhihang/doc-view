# Proposal

## Why

类预览里，同名接口可能出现用于文件去重的随机后缀，用户切换前看不出接口差别。模板设置的固定示例中，字段表与 JSON 层级不符，GET 同时带了请求体，英文界面还混有中文样例。

## What Changes

- 只在同名预览条目下方补充 HTTP 方法和路径或 Java 方法签名。选择、复制、导出、上传继续使用原对象。原生验证发现预览正文也包含文件名后缀，Markdown 的名称变量改为原始业务标题。
- 使用两种语言的固定更新用户示例，保持模板样例表格、JSON、方法及路径一致。保留已有模板变量、用户草稿、编辑器和输出格式。
- 不更改导出文件命名、平台定位字段、模板结构、持久化或目录树。除重名正文标题外，其他生成内容保持不变。

## Capabilities

### Modified Capabilities

- `document-preview-lifecycle` — 预览左栏给出同名条目的可辨识信息。
- `markdown-generation-contract` — 模板名称变量不展示整类构建时后加的文件去重后缀。
- `configuration-experience` — 设置页以插件界面语言展示能相互核对的固定样例。

## Impact

仅调整 Java 预览数据与渲染、双语资源、fixture 测试和用户手册。验证后台快照、稳定选区、两种样例以及实际 IDE 展示，沿用当前 IDE 和 Java 版本。
