# 项目文档搜索结果操作

## Why

搜索已定位接口后，开发者仍需切回实时目录重新寻找源码或生成请求。看到快照过期时，也要离开搜索页才能更新。

## What Changes

- 在现有列表提供键盘可达的原生菜单，按需定位当前方法、生成 HTTP 草稿、复制 HTTP 路径或已校验的 Markdown、按模块精确筛选。
- 过期快照提供显式更新，保留当前查询和筛选。Enter 继续打开已校验的文档。发现文档被修改时，提示先备份并处理冲突。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `project-document-library-ui` 增加针对选中条目的操作与更新入口。

## Impact

涉及工具窗口、按需 Java 源码校验、英中消息和指南。复用文档查询、生成及 HTTP 服务，不修改磁盘格式、MCP、扫描或请求生成规则。以 PSI 夹具、面板测试和原生交互核验。
