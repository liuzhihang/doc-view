# Tasks

## 1. 实现和定向回归

- [x] 1.1 后台上传准备、动作项目隔离与取消。使用 action 与取消回归测试。
- [x] 1.2 YApi PSI-free Schema。验证冷、热生成的嵌套 payload。
- [x] 1.3 设置页内跳转及同名条目预览。验证 Swing 控件与选择事件。
- [x] 1.4 四处解析修复。使用 PSI fixture 及 JSON 断言验证。

## 2. 验收

- [x] 2.1 运行 `openspec validate fix-critical-edt-ui-and-parsing-bugs --strict` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --no-build-cache --no-parallel`，记录结果。
- [x] 2.2 原生 IDEA 验证平台导航、重载预览、取消和双项目隔离。
