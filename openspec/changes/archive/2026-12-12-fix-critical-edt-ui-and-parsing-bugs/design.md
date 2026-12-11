# Design

## Context

沿用插件的 action 数据上下文、ProgressIndicator、PSI read access、DTO 缓存及平台上传结果管道。

## Decisions

- 捕获一次调用的项目与选择，后台 read action 生成 DTO，再执行不持有读锁的上传。用项目状态、PSI 有效性及同一个 indicator 控制取消。
- YApi 读取解析阶段固化的类型元数据和 Body 子树。所有复制路径保留纯数据，保持同结构的冷、热 payload。
- Settings 通过 `Settings.KEY` 定位当前对话框，按 configurable ID 选择同一窗口中的页面。
- 预览列表顺序与不可变 DTO 列表一致，稳定选行才投递渲染。将编辑器组件直接挂载于源码面板。
- Spring `RequestMapping` 从 PSI 枚举引用选首个已声明 HTTP 方法。Feign 路径在已有 Controller 路径规则之外作为 Feign 类前缀。沿用无声明时的 GET 默认值。Dubbo 收集完整参数再序列化。单独传入一个对象时保留平铺字段，多参数中的对象以参数名分组，避免同名字段互相覆盖。DTO 示例按字段解析类型判断枚举和接口。

## 验证

针对每项使用可复现的 PSI、Swing、线程或 payload 检查，随后执行全量测试、构建与 Verifier。原生 IDEA 验收单列。
