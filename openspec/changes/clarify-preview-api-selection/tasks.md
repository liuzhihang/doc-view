## 1. 预览中区分同名接口

- [x] 1.1 用真实 Java 重名和重载 fixture 复现，保留原始标题，后台生成列表信息，检查行展示、稳定选择及导出隔离。运行 `./gradlew test --tests '*PreviewLifecycleTest' --tests '*SpringMarkdownContractTest' --tests '*DocViewServiceDuplicateNameCompatibilityTest' --tests '*DubboMultiModuleCatalogTest'`。

- [x] 1.2 原生验证后区分模板业务标题与文件名，分别复测重复项和真实带后缀的名称，运行 `./gradlew test --tests '*DocViewServiceDuplicateNameCompatibilityTest' --tests '*PreviewLifecycleTest' --tests '*BatchExportBackgroundTest'`。

## 2. 模板虚构数据

- [x] 2.1 为两个框架同步样例、JSON 和中英文文案，更新用户指南和 CHANGELOG。运行 `./gradlew test --tests '*TemplateConfigurationExperienceTest' --tests '*PluginLocalizationTest'` 验证实际渲染与资源。

## 3. 回归

- [x] 3.1 运行 `openspec validate --all --strict`、`git diff --check` 和 `./gradlew test verifyPluginProjectConfiguration buildPlugin verifyPlugin --rerun-tasks --offline --no-build-cache --no-configuration-cache --no-parallel`。核对 XML 与打包内容。
- [x] 3.2 用 `./gradlew runIde --offline` 的隔离 IDEA 验证同名接口切换与模板预览，记录实际覆盖及限制。
