## MODIFIED Requirements

### Requirement: 导出下拉提供项目文档生成、打开和搜索入口

Export 下拉 SHALL 保留 Export Markdown，将现有项目文档导出入口命名为 Generate or Update Project Docs，并提供 Open Project Docs 与 Search Project Docs。新增 Review Project Changes 查看入口，保留直接生成或更新入口。

#### Scenario: 查看项目文档操作
- **WHEN** 用户打开 Export 下拉
- **THEN** 用户可分别选择 Export Markdown、Review Project Changes、Generate or Update Project Docs、Open Project Docs 或 Search Project Docs
- **AND** 打开或搜索不会触发生成或写入。仅打开菜单不扫描，主工具栏不增加按钮

#### Scenario: 打开项目索引
- **WHEN** 用户选择 Open Project Docs 且当前项目已有可读的 `index.md`
- **THEN** IDEA 打开当前项目已落盘的 `docs/doc-view/index.md`
- **AND** 不打开方法级 Scratch 文档

#### Scenario: 打开尚未生成的项目文档
- **WHEN** 用户选择 Open Project Docs 但当前项目没有可读的文档索引
- **THEN** 工具窗口显示“尚未生成项目文档”及显式生成入口
- **AND** 不扫描源码、不创建目录或文件

## ADDED Requirements

### Requirement: 用户可在更新前逐项浏览项目接口变更

在普通生成或更新之外，用户 SHALL 能先查看当前项目的只读变更清单，通过中英文标题、清晰的状态和键盘操作核对差异。用户明确选择生成或更新全部项目文档前，不执行写入。

#### Scenario: 打开清单并筛选
- **WHEN** 在导出菜单或查找操作中选择查看接口变更
- **THEN** 列出新增、修改、移出及各自数量。能区分模块、重载、路径和结构化变化，按类别和关键词缩小列表，支持键盘选择
- **AND** 清楚说明移出只影响索引。展示首次、未保存输入、跳过、内容无变化及筛选无匹配等适用提示。清除条件能恢复完整列表

#### Scenario: 查看一项差异
- **WHEN** 选择某一项
- **THEN** 可核对左侧已生成版本和右侧本次候选，新增和移出的缺失一侧为空。正文排除生成器固定包装，结构化内容能显示模板隐藏的变化。两侧只读
- **AND** 切换行、筛选或关闭后不显示错误行的结果。空列表和无匹配时清除旧差异，不发起无目标操作

#### Scenario: 关闭或确认
- **WHEN** 用户按 Esc 退出或明确选择更新全部
- **THEN** 退出不保存或发布。更新操作明确作用于整个候选，不受当前选择和筛选影响，不能用列表回车意外触发
- **AND** 过期或读取失败时保留原文件并提供重新检查的途径。未确认时不触发上传、生成请求、剪贴板或历史留存
