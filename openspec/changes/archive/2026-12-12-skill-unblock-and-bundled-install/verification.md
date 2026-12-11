# Change 1 验证记录

2026-12-01，在集成工作树 `38bc93b` 上验证。HEAD 文件树与本地 `origin/develop` 一致。候选使用现有插件版本 `1.7.2`，目标 IDEA IU `263.7307.200`、Java 25、Gradle 9.5.0。构建目录和原生配置使用独立临时路径。

## 自动化与打包

- RED：`BundledSkillPackageTest` 在旧版资源处理上执行 1 项，因 JAR classpath 没有 `/skills/doc-view/SKILL.md` 断言失败。
- GREEN：Skill 包、路径、metadata、文件事务、服务和 Swing 设置页定向回归 76 项通过。全量 `test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --no-build-cache --no-parallel` 实际执行 18 个任务，100 suites、574 tests，0 失败、0 错误、0 跳过。Gradle 使用本地缓存的依赖离线解析。
- Plugin Verifier 1.411 对精确 IU `263.7307.200` 判定 Compatible，记录既有 16 项 Experimental API 用法。构建还输出 19 条测试编译告警和 Gradle 10 弃用提示。
- 从最终 ZIP 的单个 JAR 读回 Skill 和 MCP 工具契约，原始字节与两个仓库文件各自一致。414 个生产 class 均为 major 69。GitHub Skill 下载及 ZIP 解析类保留在测试源码，候选 JAR 中没有这些类。
- 内置正文 2,382 bytes，SHA-256 `01d69274b1ee5bc757cb8b7273ba7082314652ac99a7624dd2c1c804bb5ff99f`；工具契约 SHA-256 `400aacb3bc373117e01288d995be7969d3e962c2ace58880a4a1775752ec2a17`。候选 ZIP SHA-256 `2db573085685538592b66833e8a130c7ccfb94636236572b862f09d68a55d136`，JAR SHA-256 `6e63ec7827c91c9c129f9d0606dc6cf7062a634a9347daa62f49678a7a0fc8e8`。
- 严格 OpenSpec 校验与 `git diff --check` 通过。自动化在临时项目和用户根覆盖五个预设、旧版与同版本更新、防降级、未管理或编辑过的目标保护、journal 恢复、恢复后读回取消和诊断取消。发往 GitHub Skill 源的 Java 代理选路计数为 0。

## 客户端和原生 IDEA

- 本机 ChatGPT 随附的 `codex-cli 0.171.0-alpha.13.2` 和 standalone `codex-cli 0.172.0` 在禁网沙箱与临时 HOME/CODEX_HOME 内都通过真实 `skills/list` 发现项目和全局 `doc-view`，回读的路径和 scope 精确匹配预设。
- 两套 CLI 均在仅放行回环的系统沙箱中通过 opt-in 生产服务验收。每套包括两项 JUnit 测试，记录项目和全局各五个服务检查，以及三个事务阶段各两次的独立子 JVM 硬退出和恢复。两次运行均为 0 失败、0 错误、0 跳过。
- 隔离原生 IDEA 日志确认加载了和最终 ZIP 字节一致的 JAR。该实例的 TCP 连接探针返回 `EPERM`，系统 PATH 无 Codex，ChatGPT 内置 CLI 对进程不可读。Mac 锁屏阻止了 MCP / AI 设置页交互，双范围原生安装、更新与恢复保持待验收。
- 目前文件事务测试运行在 macOS Apple Silicon。Windows、Linux 的原生文件权限、目录替换、客户端发现仍待实机验证。

## 待复测步骤

1. 用户解锁后，以隔离 config、system、plugins 与临时用户目录启动 IU `263.7307.200`，装入对应候选 ZIP 并打开虚构项目。分别使用可运行的 Codex `0.171.0+` 及无 CLI 的配置，断开外部网络。在 MCP / AI 内确认项目和全局目标各自独立。
2. 两种配置各执行双范围检查、空目标安装、由干净的旧版记录显式更新，以及 journal 中断后重启恢复。核对 `SKILL.md` 摘要、安装记录、事务清理及其他范围文件。含 Codex 的配置再执行可选发现检查。
3. Windows 与 Linux 使用独立用户目录、公开虚构项目和候选包复测两范围的路径、所有权冲突、文件移动与恢复。对每个可用客户端核对其项目或全局预设的实际发现。记录操作系统、文件系统、IDE 和客户端版本。

## 用户解锁后的原生复测

2026-12-01，在禁外网、无 Codex CLI 的临时 IDEA IU 263.7307.200 实例上打开 MCP / AI。使用已核验的 Change 5 累计候选，内置 Skill 与 Change 1 原始字节一致。分别在 Current project 和 Global 点击 Install Skill，两处均显示 Installed 1.7.2 及当前状态。全局目标使用临时用户根。点击 Check Codex Discovery 后原生页面明确显示找不到 CLI。两处实际 SKILL.md 的 SHA-256 均为 01d69274b1ee5bc757cb8b7273ba7082314652ac99a7624dd2c1c804bb5ff99f。

证据目录为 /private/tmp/doc-view-roadmap.KZZq26U3/5-native。本轮完成无 CLI 的双范围原生空目标安装、诊断与显式更新。用临时目录内的合成旧版安装记录复现 Installed 1.7.1 和 Update Skill，点击后两处均恢复 1.7.2 与上列摘要。有 CLI 的设置页操作、原生重启恢复及 Windows、Linux 仍待复测。

## 累计候选的双范围恢复

2026-12-02，隔离 macOS IDEA IU 263.7307.200 装入最终累计候选。在中文 MCP / AI 设置中，standalone Codex 0.172.0 对项目与临时全局范围分别返回已发现所选路径的 Skill。空目标安装后，关闭测试 IDEA，由独立测试 JVM 在项目 `OLD_BACKED_UP` 和全局 `NEW_IN_PLACE` 两个阶段退出并保留事务记录。重启 IDEA 后分别点击恢复，界面均回到完整的 1.7.1，再各自点击更新回到 1.7.2。两个事务记录均已清除，两个 SKILL.md 与累计候选 JAR 中的文件逐字节相同，SHA-256 为 `43532272a25945ffe6573ab5052a559d069ca966ceb9c8949aea8c1803f8c073`。证据为 `/private/tmp/doc-view-roadmap.KZZq26U3/native-8-r2/skill-recovery-verification.json`。

无 CLI 且禁外网的 profile 已原生实测安装、更新和诊断。其重启恢复由独立进程的自动化事务验收覆盖，原生无 CLI profile 的恢复与 Windows、Linux 和其余 Agent 的原生发现仍待测。

## 1.7.3 发行包的 macOS 复测

2026-12-12，在 Apple Silicon 上使用 IDEA IU `263.7307.200` 和实际 1.7.3 发行包。JAR SHA-256 为 `63d92a2710cb4711a665263ba0ba4cc1958ebe5b34705e2b5812aa053623e6c6`。

- 无 CLI 配置拒绝回环和外网 TCP，外网探针返回 `EPERM`，设置页报告找不到 Codex。在 Current project 和 Global 分别完成空目录安装、重启后恢复 1.7.1、重新更新到 1.7.3。
- 有 CLI 配置只允许回环，真实 standalone `codex-cli 0.172.0` 在两个范围均报告发现了所选路径。两处也通过安装、重启恢复和更新。每次重启前由独立测试 JVM 在真实目录事务的 `OLD_BACKED_UP`（项目）和 `NEW_IN_PLACE`（全局）阶段退出，IDE 设置页分别恢复完整的 1.7.1；更新后 journal 清除。
- 两种配置均从安装文件和记录读回版本与实际路径。更新后的 `SKILL.md` 与 JAR 字节相同，两范围分别占用独立根目录。Skill 安装、恢复和更新没有访问网络；可选 Codex 诊断只启动本地 CLI。发往旧 GitHub Skill 源的调用计数为 0。

## 1.7.3 跨系统文件和客户端验收

使用同一候选源码、IDEA SDK 和 0.172.0 官方命令行程序，在 GitHub Actions 的原生操作系统上运行独立 JUnit 测试。通过清单 JAR 缩短 JVM 启动参数，以薄应用层测试替身提供后台线程与 modality，验证真实文件系统、生产服务和真实 Codex `skills/list`。交互式 IDEA 界面的验证记录见上节。

- Ubuntu 24.04 x64 和 Windows Server 2025 x64 各执行 30 项测试，全部通过。真实 Codex 在项目与全局各通过安装、更新、精确路径发现和冲突保护等 5 个检查。两个范围在 `READY`、`OLD_BACKED_UP`、`NEW_IN_PLACE` 中分别由独立子 JVM 硬退出，每个系统的 6 个场景均恢复完整文件与 metadata。 [跨平台任务与报告](https://github.com/liuzhihang/doc-view/actions/runs/48855511803)
- Windows 首轮已通过文件事务恢复，发现检查在临时 HOME 未返回全局目标；复跑在一次性 Windows runner 的原生用户配置目录完成真实发现。跨系统快照的测试断言也统一相对路径分隔符，以比较同名目录项。修正验证代码后，本机 588 项全量、配置检查、构建、Verifier 均复跑通过，1.7.3 ZIP 与原生实测包字节一致。
- Claude Code、Antigravity 的预设路径有自动检查；Claude Code、Cursor、Antigravity、Windsurf 的客户端实际发现未执行。Windows 与 Linux 复测使用真实 CLI 和文件系统，IDEA 图形界面实测在 macOS 上完成。
