# Proposal

## Why

同一 Spring 接口的文档和 HTTP 请求可能使用不同的方法、路径和请求头。语雀按路径定位文档会让不同接口更新同一篇文章，批量上传也缺少发送前的范围核对。

## What Changes

- 对齐明确的类级 HTTP 方法与路径拼接，保留最终尾斜杠，修正无请求体场景的表单头推断。
- **BREAKING** 语雀通过 HTTP 方法和完整路径区分目标，Dubbo 通过完整方法身份区分重载。旧页面不自动更新或迁移。
- 所有多接口上传在本地准备后、发起网络请求前明确显示目标平台、当前 IDEA 项目和实际接口数，允许取消。标明工具窗口顶层导出和上传作用于整个目录。
- 本轮不改变多映射选择、HTTP 草稿拒绝条件、用户模板、平台认证配置、IDE 基线或版本号。保留其余未发布集成工作独立演进。

## Capabilities

### Modified Capabilities

- `spring-route-selection` — 类和方法的映射组合、路径末尾语义。
- `markdown-generation-contract` — 无请求体时的默认请求头及显式值优先级。
- `platform-upload-results` — 语雀目标身份、批量确认和取消。

## Impact

涉及 Java PSI、DocView、HTTP 草稿路径、批量上传、语雀和中英文动作资源。采用 IntelliJ fixture、模拟传输、打包、Verifier 及隔离 IDE 进行验证。变更同步用户指南和 Unreleased，不发布。
