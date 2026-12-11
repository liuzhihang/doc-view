# 验证记录

2026-12-01，集成工作树 HEAD `38bc93b`，构建目录隔离。自动化使用 Java 25、Gradle 9.5.0、IDEA IU `263.7307.200`。

## 自动化

定向检查覆盖四处 PSI 解析修复、同名预览与最终选区、Settings 平台 ID 选择、上传后台 read access、连续调用隔离和取消，以及 YApi 嵌套数组与对象在缓存命中时的等价 Schema。初轮发现 headless Settings 缺少窗口数据上下文与上传 fixture 在 EDT 阻塞等待，改用已验证的 Settings 模型和派发事件等待后复跑。YApi fixture 显式使用可解析集合类型的 Mock JDK。

全量 `test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --no-build-cache --no-parallel` 退出成功。共 102 个 suite、588 项测试，0 失败、0 错误、0 跳过。Gradle 记录为 `18 actionable tasks: 18 executed`。Verifier 结果为 `Compatible. 16 usages of experimental API`。

候选 ZIP SHA-256 `2c79e077674a389e380a945709df864f744e1efce5c6a1fc9fd8928cffb97998`。原始 Gradle 日志、测试 XML 和报告位于 `/private/tmp/doc-view-roadmap.KZZq26U3/2`。

## 原生及补验

用户解锁后在隔离 IU 实例用本阶段候选，依次检查 Platform Integrations 三个按钮均在同一设置窗口内跳页；从含两个同名/重载端点的类打开预览，核对各自正文与源码滚动；打开两份虚构项目，在一个项目启动目录/窗口上传并取消准备，用回环接收器确认取消后无后续请求，另一个项目的选择与上传不受影响。当前验证未操作原生窗口或真实平台。

## 用户解锁后的原生复测

2026-12-01，在隔离 IDEA IU 263.7307.200 和 Change 5 累计候选中打开 Platform Integrations。分别通过总览的 YApi、ShowDoc 与 YuQue 按钮进入对应设置，使用 Settings 的 Back 返回总览。三个目标的页面标题均在同一个 Settings – Doc View Native QA 窗口显示。测试使用虚构项目和空凭据。Preview 重载、上传线程取消及双项目仍按上面的步骤复测。

## 原生重载预览

2026-12-02，在隔离 IDEA IU 263.7307.200 加载已核验的 Change 6 累计候选。通过 Java 编辑器的 Doc View 动作打开 example.CustomerController。预览分别列出两个 customer 重载和 customers。先检查 long 版本显示 /customers/{id}，再选 String 版本，正文切换为 /customers/by-name/{displayName}，窗口未崩溃。上传准备的原生取消与双项目仍待补验。

## 累计候选的双项目验证

2026-12-02，两个隔离的 IDEA 项目同时打开，相同限定类名与相同路由分别生成 4 个和 3 个接口。两个实体 JSON 分别只包含 northCode 和 southCode。当时还在累计候选上完成了 YApi 回环批量上传。下列记录使用只包含 Change 1–2 的正式发行包。

## 1.7.3 发行包的原生复测

2026-12-12，在 macOS Apple Silicon 上使用 IDEA IU `263.7307.200` 和 1.7.3 发行包。

- 从 Platform Integrations 的 YApi、ShowDoc、YuQue 卡片进入对应页面，三个均在同一个 IDEA Settings 窗口内切换。
- 同一个 `example.CustomerController` 的两个 `customer` 重载可分别选中，正文按选中行切换到 `/customers/{id}` 和 `/customers/by-name/{name}`。同时打开的 North、South 两个项目使用相同限定类名与路由，预览分别只出现各自的 `northCode` 或 `southCode`，并保留嵌套 `address.street`。
- North 目录含 3,002 个端点。从目录工具栏执行 Upload to YApi，使用仅监听回环的测试调试器在 `RootNode.docViewList` 入口暂停后台准备线程。IDE 窗口保持可操作，点击后台 Processes 面板的 Cancel 后显示 Stopping，恢复线程后任务退出。回环服务访问记录总数在取消前后相同，取消产生 0 个请求。
- 随后从 South 的重载预览执行 Upload All。回环服务收到两个读请求和两个保存请求，两个保存分别对应两条重载路由，均包含 `southCode` 和嵌套 `address.street`，均无 `northCode`。南北项目使用隔离的设置和合成凭据。
