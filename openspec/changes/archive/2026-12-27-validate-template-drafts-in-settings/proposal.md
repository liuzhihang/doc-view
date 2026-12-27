## Why

模板预览报错仍能保存，之后每次生成都可能失败。仅需重置一个框架时，现有入口会同时覆盖两份草稿。

## What Changes

- 在模板预览中区分语法错误和样例渲染失败，支持返回对应位置。
- 应用时先校验两份模板，语法有误时保留草稿并停止本页全部写入。
- 优先恢复当前框架，保留恢复全部和分别确认的入口。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `template-editing-preview` 增加错误定位和按范围恢复。
- `template-settings-lifecycle` 增加保存前的语法检查。

## Impact

仅涉及模板设置、预览协调、消息和指南。沿用现有 Velocity 和项目设置，不变更生成结果、默认模板、接口预览或平台依赖。
