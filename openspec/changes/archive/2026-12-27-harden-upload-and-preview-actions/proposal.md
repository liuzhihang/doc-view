# Proposal

## Why

无参 Dubbo 方法在 YApi 上传时可能在已建分类后失败，Spring 参数被统一放在查询栏，批量结果也难以核对。用户在预览中导出取消后丢失阅读位置，编辑器入口还会保存其他文件。

## What Changes

- 区分 YApi 路径、查询、表单和 JSON，处理空请求。**BREAKING** Dubbo 按签名使用独立稳定路径，旧记录保留。YApi 和 ShowDoc 同批目标冲突时先停止。
- 三平台批量上传提供逐项结果、打开成功链接和确认后仅重试明确失败项的操作。远端结果不明时提示核实。
- 从当前预览定位源码、生成 HTTP 请求草稿，导出与取消批量上传确认后保留预览焦点。混合批次明确标注需要核对的条目。编辑器只同步 PSI。
- 开发包改用 `1.7.4-SNAPSHOT` 和对应中英文更新摘要。正式版本、发布和归档另行处理。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `platform-upload-results` 约定 YApi 请求和批次预检、结果、重试。
- `document-preview-lifecycle` 约定当前接口动作、导出窗口生命周期和编辑器未保存内容。
- `release-metadata-consistency` 区分本地开发包与正式包。

## Impact

影响 Spring 参数 DTO、上传服务和 HTTP 响应分类、预览 Swing 动作、编辑器上下文、国际化、构建版本与指南。沿用现有 Java 和平台依赖。普通文件名、搜索和模板独立迭代。不改项目文档格式、Markdown 模板、MCP 工具或平台认证方式。用 Java fixture、本机假服务、UI 回归、打包读回与精确平台 Verifier 验证。
