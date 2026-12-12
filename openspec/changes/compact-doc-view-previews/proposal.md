# 收紧接口预览的阅读间距

## Why

模板样例预览的首屏常常只读到接口描述，路径、请求方式和参数还要滚动。预览弹窗和设置页共用同一个 Markdown 渲染入口，可以在不改动用户模板的前提下改善两个入口。

## What Changes

- 收紧预览中的段落、列表和表格间距，强化小节分组，长路径在窄窗可读。
- 保持原文字号、主题色、代码缩进和 JSON 高亮。原始 Markdown、复制、导出、上传及 IDE 自带文件预览不变。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `preview-presentation` 约束两个预览入口的阅读样式及其作用范围。

## Impact

仅调整 Doc View 的 Markdown 预览 HTML，沿用现有 Java、Markdown 插件和 JCEF。用渲染契约、原文回归和 IDEA 原生预览核验。
