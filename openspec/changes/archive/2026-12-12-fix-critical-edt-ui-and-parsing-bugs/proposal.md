# Change 2 修复上传线程边界、预览和解析缺陷

## Why

目录大批量上传阻塞 EDT，YApi Schema 受缓存及 PSI 读权限影响，同名方法预览、平台导航和四处解析已出现回归。

## What Changes

- 在可取消后台任务准备工具窗口和目录上传，动作上下文跟随单次调用。
- 在生成阶段捕获 YApi Schema 所需类型信息，缓存命中仍输出嵌套结构。
- 平台按钮使用当前 Settings 页导航。预览按条目位置选择，源码编辑器拥有滚动条。
- 修复 Dubbo 多参数、Spring 枚举路由、Feign 类路径和 DTO 枚举与接口示例。

## Capabilities

### Modified Capabilities

- `platform-upload-results` — 后台准备和 YApi Schema。
- `integration-settings-lifecycle` — 平台按钮页内跳转。
- `document-preview-lifecycle` — 同名及重载条目和选行。
- `markdown-generation-contract` — 路由和 JSON 示例。

## Impact

Java 动作、PSI、DTO、YApi 序列化与 Swing 控件。验证采用虚构项目、本地 payload 测试与隔离构建。
