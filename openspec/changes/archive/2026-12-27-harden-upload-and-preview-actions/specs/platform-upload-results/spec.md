## ADDED Requirements

### Requirement: YApi 根据实际绑定构造接口请求

系统 SHALL 用 Java 绑定名称和位置生成 YApi 参数，保留说明、示例和适用的必填标记。Markdown 名称与栏目保持不变。不额外支持文件、复杂自定义注解或动态路由推断。

#### Scenario: 路径参数和查询共存
- **WHEN** Spring 或 Feign 方法 GET /users/{id} 含 @PathVariable("id")、@RequestParam("q") 和文档显示别名
- **THEN** req_params 仅含 id，req_query 仅含 q，req_body_form 为空
- **AND** 添加 JSON 请求体的 POST 依旧将查询参数与 JSON Schema 分开

#### Scenario: 表单
- **WHEN** 非 GET/HEAD 方法声明 application/x-www-form-urlencoded，且同时存在路径参数和表单字段
- **THEN** 表单字段仅写入 req_body_form，路径参数只在 req_params，静态 Header 仍按原规则生成

#### Scenario: 无参和重载的 Dubbo
- **WHEN** 上传 ping()、find(Long) 和 find(String)
- **THEN** 使用各自稳定的 POST /Dubbo/ 路径，重复上传相同签名保持原目标，重载和跨类接口不共用目标
- **AND** 无参方法使用空 JSON 对象的 Schema，不因 contentType 为空失败，不查找、改写或删除旧版目标

### Requirement: 整批实际目标冲突阻止任何上传

系统 SHALL 在读凭据和远程请求前检测同批重复的 YApi 方法与路径或 ShowDoc 目录与页标题，保留语雀既有检查。

#### Scenario: 后两篇目标重复
- **WHEN** 用户确认三条接口，后两条具有相同目标
- **THEN** 提示目标重复，不读凭据、不请求分类、不上传任何一篇
- **AND** 不同 HTTP 方法或不同 ShowDoc 目录允许同路径或同标题

### Requirement: 上传结果可核对且只重试确定失败

三平台批量操作 SHALL 在确认平台、IDE 项目与成员后按顺序处理，提供汇总和逐项状态，成功可打开链接。空集合和单篇沿用原有确认及成功操作。响应和凭据信息 MUST NOT 出现在错误、日志、摘要、嵌套异常或重试提示中。

#### Scenario: 部分失败
- **WHEN** 多篇中一篇成功，一篇收到明确业务拒绝，一篇写入后超时或得到无法确认的响应
- **THEN** 区分成功、明确失败、结果待核对，未开始项单列，不弹出逐篇通知
- **AND** 只有明确失败项能在用户再次确认且目标未变时重试，成功、未执行和待核对项不重放

#### Scenario: 取消、关闭或配置变化
- **WHEN** 用户取消确认、取消后台任务、项目关闭或目标配置变更
- **THEN** 不继续发送，不把取消伪装成成功或普通失败。目标改变后未发出的成员标为未执行
- **AND** 不做远端回滚承诺，不因重试省略配置检查

### Requirement: 平台目标和传输字段按本批次核对

插件 SHALL 在确认时识别平台设置与本项目对应凭据的修改，在发送与重试边界停止旧批次。只从明确支持的绑定构造请求。明细 SHALL 允许区分重名成员，不暴露上传服务地址和密钥。

#### Scenario: 同地址更换 ShowDoc 项目
- **WHEN** 在 Doc View 设置里更换 API Key 或 Token，服务地址未变
- **THEN** 旧批次停止，不能沿用旧的失败集合向新项目重试。保留凭据或修改其他平台不使目标过期

#### Scenario: Spring 展示名和非查询绑定
- **WHEN** 请求头没有显式绑定名且带 OpenAPI 展示名，同时方法包含 Cookie、请求属性、会话属性或其他不支持的独立绑定
- **THEN** YApi 使用请求头的 Java 绑定名。上述其他绑定不冒充 Query 或 Form，原 Markdown 保留

#### Scenario: ShowDoc 拒绝且错误回包没有成功结构
- **WHEN** ShowDoc 返回明确的非零数字业务码，data 为数组或字符串
- **THEN** 结果记为明确失败，不记录错误正文。业务码缺失或成功数据不完整仍需核对

#### Scenario: 重名结果
- **WHEN** 用户查看同名的批量上传结果
- **THEN** 用已捕获的 HTTP 方法与路由、Dubbo 签名或 ShowDoc 目录区分目标，不在通知中保留源码对象

#### Scenario: 混合结果的提示
- **WHEN** 同一批次中有成功项和待核对项
- **THEN** 批次提示明确指出需要核对的是标为待核对的条目。只有选中成功项时可打开和复制链接
