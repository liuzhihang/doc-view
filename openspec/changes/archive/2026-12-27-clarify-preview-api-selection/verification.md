# 验证记录

2026-12-12，macOS arm64，IDEA IU 263.7307.200。完整构建结果与[同一候选的联合检查](../2026-12-27-align-http-docs-and-upload-scope/verification.md)一致。

## 预览与模板回归

- 首次运行预览和样例用例，补齐测试夹具的 PostMapping 后重新确认 47 项中有 4 项失败。原界面只显示名字，原固定样例在 GET 中带请求体，JSON 与字段表不一致。改动后 47 项全部通过。
- 首轮原生验收发现同名列表已经正确，第二篇正文仍有文件去重后缀。补充两条失败回归，再分离业务标题与去重名。后续包含预览、批量文件导出、模板、HTTP 和上传的 100 项均通过。用户原名 `user_abcde1` 原样保留，第二篇有独立文件名，Markdown 仍使用原名。
- 真实 Java fixture 覆盖 HTTP 同名不同路由、相同路由不同签名、Dubbo 重载、普通行高度、切换后对应正文和导出，保留调整中选区和后台 PSI 读取约束。模板检查两个框架的请求、响应字段与 JSON 对应关系，默认模板哈希和用户持久化配置规则不变。

## 原生窗口

`runIde --offline` 初始缺少可选的 Compose 热重载依赖。只在临时 Gradle 初始化脚本关闭该工具，未修改项目构建。启动后确认 Doc View 已加载，DocViewDemo 完成索引。界面工具无法连接 Gradle 启动的通用 Java 窗口，结束该进程后以同构建的 IDEA 应用复用隔离配置、系统目录与插件。实际交互在该应用完成。

- 英文深色界面下，两条 User details 分别显示 GET /users 与 POST /users，切换后正文方法同步变化。设置页 Spring 样例显示 PUT，Dubbo 样例显示 DemoUserService.updateUser。
- 更新候选后在简体中文深色界面复测。切到第二行，正文标题仍为 User details，方法为 POST，路径为 /users，未出现随机后缀。模板设置两个框架都显示预览完成。目视检查请求表中 displayName 和 active 与嵌套 JSON 一致，响应 userId 位于 user 下。
- 标题等模板静态文字仍按用户当前模板展示，界面语言只影响虚构示例的说明和界面提示。未在浅色主题、多种缩放或其他操作系统做同等原生验收。
