# 缩短项目接口文档的编辑器标签

## Why

项目接口页的稳定文件名包含完整 SHA-256。实测打开一份短方法文档就占用约 710 个逻辑像素，切换多个接口时难以辨认。

## What Changes

- 在当前项目的接口页使用紧凑的类名、方法和区分标记，保留 IDE 的完整路径提示和实际文件名。
- 限定于有匹配 Doc View 身份标记的接口页。普通 Markdown、索引、其他项目文件和无法安全识别的文件沿用平台标题。
- 不变更文件命名、索引、内容、搜索打开校验、导出或写入策略。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `project-document-library-ui` 增加受限的接口页标签展示规则。

## Impact

单独注册 IntelliJ `editorTabTitleProvider`，使用 Java 和现有身份编码，不引入依赖或调整平台基线。通过真实文件、负例、IDEA 标签与 Plugin Verifier 检查。
