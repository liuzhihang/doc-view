# Doc View Codex Skill 发行与验收

本文说明如何从固定源码生成 Skill archive，以及怎样分别验收当前项目和全局安装。检查更新读取公开发行信息和安装记录；查询成功时只原子更新独立的最近成功检查时间，不写 Skill、安装记录或 writer lock。安装或更新只由 IDEA 设置页中的明确操作触发。Skill 包内的文件作为数据写入，不会执行包内脚本。

## 发布包组成

官方发行需要同一 Doc View GitHub release 中的两个资产：

- `doc-view-skill-X.Y.Z.zip`：仅含 `doc-view/SKILL.md` 等 Skill 正文文件。
- `doc-view-skill-X.Y.Z.manifest.json`：绑定稳定 `vX.Y.Z` tag、tag commit、仓库源目录、每个文件的路径/长度/SHA-256、MCP tool contract 版本与指纹、兼容的 Doc View 插件版本区间，以及 ZIP 大小和 SHA-256。

打包器读取 tag commit 中的文件，不从工作树复制，也拒绝未提交改动。ZIP 固定路径顺序、时间戳、权限和压缩方式；archive ≤4 MiB，展开后≤8 MiB，单文件≤2 MiB，最多64个文件。SHA-256用于校验字节与manifest相符；manifest本身不签名，因此发布准备还必须确认commit已进入官方仓库、tag指向该commit且GitHub Release资产回读与本地摘要相同。

从干净的官方仓库checkout开始，版本文件应为稳定插件版本，且release tag已存在并解析到待发布commit。示例：

安装器下载时还会核对commit对应的tree与Skill文件集合，逐文件比对Git blob身份；Git commit与tree是不同对象，参见[GitHub Commit API](https://docs.github.com/en/rest/git/commits)和[Tree API](https://docs.github.com/en/rest/git/trees)。两种API响应分别限制1 MiB，递归树被截断时停止，不把不完整树当作验证成功。

```bash
python3 tools/doc-view-skill/package_skill.py \
  --repo . \
  --commit <40-character-commit-sha> \
  --tag v1.7.1 \
  --tool-contract-version 1 \
  --expected-tool-contract-fingerprint <64-character-sha256> \
  --minimum-plugin-version 1.7.1 \
  --maximum-plugin-version-exclusive 2.0.0 \
  --output build/skill-release
```

打包器核对 `origin` 指向 `https://github.com/liuzhihang/doc-view` 的 HTTPS 或 SSH 地址、工作树干净、tag匹配commit、commit中的插件版本落在指定区间、MCP契约匹配。它不会创建tag、推送代码或上传Release资产；发布者仍需在目标GitHub release上核对tag、commit和两个资产。不要把本地生成的manifest单独发给客户端。

## 本地候选包

2026-11-13候选包位于隔离验收目录 `build/skill-acceptance-2026-11-13/package/artifacts/`。它绑定一个只存在于该目录下临时Git仓库的snapshot commit和本地tag `v1.7.0`，来源字节为当前 `skills/doc-view/SKILL.md` 与 MCP contract；snapshot中的插件版本属性按候选插件版本规范化为 `1.7.0`。该commit/tag未在GitHub存在或发布，假设的origin配置也只在临时仓库使用。它用于测试包格式、hash、兼容字段和两范围文件事务，不能被描述为官方Release或直接通过官方更新检查获得。

archive内仅有 `doc-view/SKILL.md`，大小2,514 bytes；ZIP SHA-256为 `f0f50211f7492167f99f391d0e740c4880bf69146d2989d6342b6267333955f9`，manifest SHA-256为 `769fa25fb8eec8174dd6413b45f9bc3647f1e5539f69bd2b391ce16e3226c634`。绑定snapshot commit `2f5d64a30ade5e3cfaa50c8c42b58273f497d37a`，contract version `1`，contract fingerprint `sha256:d52b6361ac04342f08c41b83f2ac2d7aa5acdc20c99f24d23bc9646d3fbca3ff`，插件兼容范围 `[1.7.0, 2.0.0)`。两次重复构建的ZIP和manifest相同，且ZIP成员、完整性校验和内容摘要回读通过。机器摘要见 `build/skill-acceptance-2026-11-13/package/package-verification.json`。

## 两种安装范围的验收

| 范围 | 验收根 | 默认 Codex 目标 |
| --- | --- | --- |
| 当前项目 | 隔离的临时项目目录 | `<project>/.agents/skills/doc-view` |
| 用户级 | 隔离的临时 HOME | `<HOME>/.agents/skills/doc-view` |

### 当前未发布实现：Phase 1 / Change 1

从插件 1.7.3 起，支持以下内置 Skill 流程。检查、安装和更新读取插件 JAR 中的 `skills/doc-view/SKILL.md`，恢复使用本地事务记录和备份。四种文件操作均可离线完成，Codex CLI 仅用于可选发现检查。检查只更新隔离状态目录中的最近检查时间；安装与更新写入所选目录及独立安装记录。恢复只恢复最近一次事务留下的完整状态；恢复后如需安装新版，可再单独触发更新。

默认 Codex 项目级和用户级目标使用共享 Agent Skills 的 `.agents/skills/doc-view`。可选客户端预设使用 Claude Code 的 `.claude/skills/doc-view`（项目级/用户级）和 Antigravity 的 `.gemini/config/skills/doc-view`（用户级）。这些是安装目标；客户端能否自动发现仍由各自官方目录规则决定。当前 opt-in 测试覆盖 Codex 的 Project/User 两范围，不覆盖 Claude Code 或 Antigravity 的原生发现。

Codex 诊断由用户显式触发，候选程序由调用方提供。诊断读取 `codex --version`，并在 Skill 已安装时调用本地 `app-server --stdio` 的 `skills/list` 核对名称、范围和精确文件路径。它不参与本地检查、安装、更新或恢复的准入；缺少 CLI、诊断失败或目录未被发现都不会阻断这些文件操作。Change 1 不再锁定某个精确 Codex build 或操作系统架构。

当前隔离验收关注以下行为：

1. **本地检查与首次安装**：未安装时检查只写最近检查状态；显式安装把 JAR 内置文件写入选定范围，并记录 bundled 来源与精确文件摘要。
2. **更新**：在隔离目标中以本地旧版文件和合法 metadata 建立基线，再通过生产服务更新到当前内置文件；不访问网络。
3. **用户修改保护**：修改已管理的 `SKILL.md` 后，检查返回冲突，更新不覆盖用户内容，另一范围保持不变。
4. **进程崩溃恢复**：两个 Codex 范围分别在 READY、OLD_BACKED_UP、NEW_IN_PLACE 阶段由独立 JVM 执行 `Runtime.halt`；父进程通过生产 `restore` API 恢复并核对旧版文件、metadata 与事务清理。
5. **可选真实客户端诊断**：对两个已安装范围调用显式诊断，要求 Codex 数字版本线为 `0.171.0` 或更高，并由 `skills/list` 找到对应文件。

过去通过外部 release source 测试的 archive 下载、离线重试与发布资产核验属于旧流程历史；其包格式工具、SHA-256 资料和各版本验收记录仍保留在本文下方。它们不属于当前内置来源 opt-in 套件的验证范围。

## 重跑内置 Skill 与进程恢复 opt-in 验收

使用当前源码编译的测试类和 Java 25 显式运行。`DOC_VIEW_ACCEPTANCE_CODEX` 必须指向可执行文件的绝对路径；真实客户端需为 Codex CLI `0.171.0` 或更高版本，预发布后缀按数字版本部分判定。此命令不再读取外部 manifest 或 archive：

~~~bash
env \
  DOC_VIEW_ACCEPTANCE_OUTPUT="$PWD/build/skill-acceptance-current/bundled-client" \
  DOC_VIEW_ACCEPTANCE_CODEX="/absolute/path/to/codex" \
  ./gradlew test -I tools/doc-view-skill/acceptance.init.gradle \
    --tests '*CodexSkillReleaseAcceptanceTest' --rerun-tasks --no-build-cache --no-parallel
~~~

`real-codex-lifecycle.json` 记录两个 Codex 范围各自的本地检查、显式版本诊断、内置首次安装、更新后真实 `skills/list` 发现和用户修改保护（共 10 条场景记录）。`jvm-crash-recovery.json` 记录两范围各三个崩溃阶段及生产恢复 API 的结果（共 6 个独立子 JVM）。测试的项目、metadata 与 `CODEX_HOME` 均使用临时目录，无 GitHub 发行源调用。

Windows 上的真实全局发现使用系统账户配置文件。请在一次性 Windows 用户或全新托管 runner 上运行，并将 `DOC_VIEW_ACCEPTANCE_WINDOWS_PROFILE` 设为当前账户的原生完整目录。测试拒绝已有 `.agents` 的账户。该测试会在一次性账户根目录中写入测试 Skill；进程崩溃恢复仍使用单独的临时目录。

GitHub 正式 release 资产的可重复打包、manifest 与 archive 校验仍使用本文前面的 `package_skill.py` 工具说明；保留该流程便于核验历史发行物，但当前设置页的安装、更新和恢复不再下载这些资产。

## 正式发布边界

Skill正式发布还依赖`doc-view-mcp-tools`的发布范围取消与项目生命周期验收，以及正式包的Project/Global安装、更新、取消和故障恢复。完成本地archive构建、注入测试源验收或`skills/list`发现，均不能单独解除这些门槛。GitHub Release上传和版本发布须经独立发布授权及完整[发布检查清单](release-checklist.md)核对。

## 1.7.0 GitHub 预发布资产

[GitHub v1.7.0](https://github.com/liuzhihang/doc-view/releases/tag/v1.7.0) 保留插件 ZIP、Skill ZIP 和 manifest，绑定源码 commit `1612cdc3ac62323c04fca0301843a0a0be5e8f0c`。ZIP 正文与前述本地候选相同；GitHub 资产字节已回读。Release 目前标记为 prerelease 且非 Latest，生产下载器只读取稳定版，因此不会将它作为可安装的最新 Skill。manifest 指纹为 `sha256:400aacb3bc373117e01288d995be7969d3e962c2ace58880a4a1775752ec2a17`，SHA-256 为 `d1d1865697720f25c0069adb080fa6b889ed986dedbe0d4133ae0a63a070d17b`。IDEA 原生安装、更新及恢复状态见[1.7.0验收记录](release-1.7.0.md)和[1.7.1补丁记录](release-1.7.1.md)。

## 1.7.1 稳定版历史

[GitHub v1.7.1](https://github.com/liuzhihang/doc-view/releases/tag/v1.7.1) 已正式发布，tag commit 为 `0894d9e427827a49eb3e2142bc674c8a5941fc83`。Skill ZIP SHA-256 为 `f0f50211f7492167f99f391d0e740c4880bf69146d2989d6342b6267333955f9`，manifest SHA-256 为 `6292b59596c11394c00374da20c12e7c3db76e6e62511ce6deb22b21d7da9828`；manifest 绑定 contract version 1、指纹 `sha256:400aacb3bc373117e01288d995be7969d3e962c2ace58880a4a1775752ec2a17` 和插件范围 `[1.7.1, 2.0.0)`。官方附件均已下载回读；正文 ZIP 与旧版相同不代表 manifest 或发布身份相同。

1.7.0 两范围官方首次安装通过后，原生重启恢复发现按钮禁用问题；1.7.1 已修复并在最终插件 ZIP 中完成两范围恢复和官方 1.7.0→1.7.1 更新。当前项目、隔离全局 HOME 的实际 Codex 发现、进行中取消保留旧文件、再次更新成功、用户修改保护及范围隔离均通过。取消时确认操作处于 Working，未定位具体下载/暂存阶段；journal 为受控注入，子 JVM 强制退出恢复另有自动证据。未将首次安装、升级及不同包的证据混为同一检查。

2026-11-14 Marketplace 公开接口确认插件 1.7.1 已审核并列出；Skill 发行资产已经可由生产安装器通过 GitHub 稳定 Release 获取。自动安装仍限 macOS Apple Silicon 与 `codex-cli 0.167.0-alpha.4.1`，其他 build/系统不承诺支持。详情及未覆盖项见[1.7.1 发布记录](release-1.7.1.md)。

## 1.7.2 插件候选与 Skill 资产复用（2026-11-20，未发布）

1.7.2 候选在 macOS Apple Silicon 上针对实际 `codex-cli 0.169.0-alpha.11.1` 验证了客户端发现、当前项目/全局两范围安装与更新、同格式既有安装记录识别，以及真实自然 Codex 文档工作流。Skill OpenSpec 的 25/25 项已完成并归档；包括 IDEA `File → Close Project` 在 Skill 暂存期间取消后的事务清理、资源回收、重开与官方安装。验收范围和原始记录见[归档任务](../openspec/changes/archive/2026-11-20-doc-view-client-skill/tasks.md)、[自然工作流](../openspec/changes/archive/2026-11-20-doc-view-client-skill/verification-2026-11-20-skill-natural.md)与[官方取消/关闭项目](../openspec/changes/archive/2026-11-20-doc-view-client-skill/verification-2026-11-20-official-cancel.md)。最终插件工件与公开渠道见[1.7.2 发布记录](release-1.7.2.md)。

本次插件候选不改变 MCP tool contract，也不修改 Skill 正文，因此继续复用 GitHub v1.7.1 的 Skill ZIP 与 manifest，不单独发布 1.7.2 Skill 资产。v1.7.1 manifest 的 Doc View 插件兼容范围为 `[1.7.1, 2.0.0)`，包含插件 1.7.2；安装器还会检查本地 MCP contract fingerprint。

生产下载器读取最多 50 条 stable、非 draft/prerelease GitHub releases，并寻找与各 tag 同版本的 Skill ZIP/manifest。某个版本两个资产都没有时会跳过该 release 并继续检查较旧版本；仅缺其中一个则拒绝该候选。因而，当 v1.7.2 作为 plugin-only release 且不附 Skill 资产时，按当前实现会继续找到 v1.7.1 的配对资产；这项源代码路径判断不冒充对尚未公开的 v1.7.2 GitHub Release 的线上回读。找到候选后仍需验证 manifest 与 tag commit、插件版本范围和 MCP contract 指纹。
