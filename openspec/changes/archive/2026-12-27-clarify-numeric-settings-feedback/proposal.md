# 改进设置页的数字输入反馈

## Why

生成规则标题上限 `040` 保存为 `40`，原输入未更新导致修改状态不消失。YApi 项目 ID 为零或溢出时，原提示仍要求输入数字。

## What Changes

- 成功应用标题上限后回显规范数值，避免重复保存。
- 说明项目 ID 可留空及正整数上限。两个字段校验失败时保留草稿并提供回到问题字段的方式。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `java-documentation-metadata` 补充注释标题上限的保存反馈。
- `integration-settings-lifecycle` 补充项目 ID 取值提示和非法输入的修正操作。

## Impact

限于两个设置表单及中英文消息。保留当前解析范围、验证时机和凭据写入顺序，不增加配置项。验证无效值、重复 Apply、修改状态、Reset 及键盘修正。
