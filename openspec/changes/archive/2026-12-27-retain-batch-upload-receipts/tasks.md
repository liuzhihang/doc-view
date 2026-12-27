# Tasks

## 1. 取消和报告

- [x] 1.1 更新旧的取消静默用例并补回执测试，在隔离镜像执行 `./gradlew --offline --no-parallel --no-build-cache --no-configuration-cache test --tests '*DocViewUploadServiceTest' --tests '*UploadReceiptTest'` 确认旧实现失败。
- [x] 1.2 实现分阶段取消与单次通知，重跑上述命令验证写入前、在途、返回后和单篇边界。
- [x] 1.3 在真实平台服务与模拟传输上验证取消时的明确返回、请求交付前和配置预检边界，复跑 `UploadReceiptTest` 与平台传输回归。

## 2. 结果操作

- [x] 2.1 实现只读重看、首异常定位、筛选、复制与首次重试隔离。执行 `./gradlew --offline --no-parallel --no-build-cache --no-configuration-cache test --tests '*UploadResultsDialogTest' --tests '*UploadWorkflowTest' --tests '*PlatformUploadTransportTest'` 验证控件和原有上传逻辑。
- [x] 2.2 整合中英文资源、用户文档和 CHANGELOG，核对复制内容、重看和取消边界说明一致。
- [x] 2.3 复现复制成功无反馈，补充 UploadResultsDialogTest 验证异常与单篇链接复制后的就地确认，复测隔离 IDEA。

## 3. 集成核验

- [x] 3.1 在合并候选执行 `openspec validate retain-batch-upload-receipts --strict` 和 `./gradlew test`，核对结果。
- [x] 3.2 在隔离 IDE 用模拟服务复核混合报告关闭、取消重试、通知重开、键盘与取消回执，记录未验场景。
