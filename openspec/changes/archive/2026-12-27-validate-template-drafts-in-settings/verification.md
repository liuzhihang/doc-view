# 模板设置验证

## 2026-12-12 隔离定向测试

在临时源码镜像中使用 JBR 25 和 IU 263.7307.200。镜像从 develop 的 1c650f6 工作区复制，含当时的本地改动，构建版本仍为 1.7.3。并行开发的 ProjectSearchSourceTest 当时缺少其实现，初次编译失败后只将该测试移出镜像源码目录。共享工作区保留原状。以下结果仅覆盖列出的模板相关套件。

- 旧实现运行 31 项，4 项失败。错误草稿可以保存，预览没有定位按钮，更多菜单和单独恢复操作不满足新要求。
- 修复后运行 5 个套件、38 项测试，失败、错误、跳过均为 0。覆盖两份错误草稿、输出项未部分写入、首个错误定位、修正后保存、当前及全部恢复、取消、固定样例执行失败与语法错误的区别。两个指南的相对链接文件均存在。
- 语法检查仅使用 Velocity 解析，线程调度和取消保护另经代码检查。未用测试量化大模板时延或模拟真实取消时机。

```sh
./gradlew test --tests '*TemplateSettingsLifecycleTest' --tests '*TemplateConfigurationExperienceTest' --tests '*CompactSettingsActionsTest' --offline --no-build-cache --no-configuration-cache --no-parallel
./gradlew test --tests '*Template*Test' --tests '*CompactSettingsActionsTest' --offline --no-build-cache --no-configuration-cache --no-parallel --rerun-tasks
```

## 集成复核步骤

1. 在隔离项目中打开模板与输出，Spring 和 Dubbo 都输入 `#if(`。预览 Spring 应显示第 1 行第 5 列，点击定位错误后直接键入字符核对插入点。
2. 切换到输出选项，修改前缀，应用后应返回 Spring。修正 Spring 后点确定，应返回 Dubbo。确认草稿仍在，取消重开检查两份模板和前缀均未部分保存。
3. 分别修改两份草稿，在 Dubbo 预览中取消恢复，检查模式和草稿。确认恢复当前后，Spring 草稿仍在。确认恢复全部后检查两份默认值，应用后重开。
4. 核对浅色中文和深色英文错误状态、焦点及窄窗口可读性。全套测试、插件包、Verifier 与原生结果由集成工作区单独记录。

## 2026-12-12 英文原生验收

隔离的 macOS IDEA IU 263.7307.200，英文 Islands Dark，JAR `351716a9d144`。使用固定样例和临时项目，未在日常项目中修改配置。

- Spring 草稿 `#if(` 的预览显示第 1 行第 5 列。点击定位后立即输入 QA，文本成为 `#if(QA`。撤销后，Apply 和 OK 均被拒绝，确认错误弹窗后设置页保留草稿和焦点。
- 在 Dubbo 草稿加入单独标记，取消恢复后仍在。确认只恢复 Spring，Dubbo 标记仍保留。将 Dubbo 改为语法错误，在 Spring 页点 Apply 可回到 Dubbo。
- 取消恢复全部时草稿保留。确认恢复全部后，两份模板都回到默认值，Apply 与 OK 可用且能正常关闭设置。

## 中文浅色设置与回读

中文设置实测 JAR `67a4ead2a045`，简体中文、Islands Light。设置窗口截图为 1800 × 1400 物理像素，模板编辑、输出选项、Spring、Dubbo 和预览工具均可达。没有覆盖全部小屏和缩放组合。

- 两份草稿都改为 `#if(`。预览提示 Spring 第 1 行第 5 列，定位后直接输入 QA 得到 `#if(QA`。撤销输入，切到输出选项修改固定前缀并点应用，失败后回到 Spring 错误位置，输入内容保留。
- 取消恢复当前后仍为错误草稿，确认只恢复 Spring 再点确定，回到 Dubbo 第 1 行第 5 列。取消恢复全部后错误草稿和临时前缀仍在。取消整个设置窗口再重开，两份模板均是原文，前缀为空，应用按钮禁用，项目 XML 中没有临时前缀。
- 分别写入不同标记，确认恢复全部。两份模板都回到原值，分别点击预览均提示预览完成。

## 开发包集成结果

`1.7.4-SNAPSHOT` 全量执行 689 项测试，零失败、错误或跳过。配置检查、构建和 IU 263.7307.200 的兼容性验证均完成。安装包哈希、实验性 API 使用、候选差异及未验范围见[本轮集成验证](../2026-12-27-harden-upload-and-preview-actions/verification.md)。
