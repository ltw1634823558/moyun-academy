# Android lint 维护记录

2026-12-15 对 v0.3.1 的 31 条警告逐项分类。v0.3.2 将自适应图标移至最低支持版本可用的资源目录。离线判题依赖 JavaScript，仅在创建判题 WebView 的函数内标记例外。设备测试覆盖正确与错误答案，以及两次判题之间的页面状态隔离。

以下 29 条版本提示继续显示在 lint 报告中。维护者每周随 Dependabot PR 复核。安全修复优先，涉及兼容性变化的更新单独提交。每批升级运行 `python tools/check_release.py --base v0.3.2`，核对运行时许可清单差异，并通过设备测试。

| 提示涉及的组件 | 条数 | 升级和验收条件 |
|---|---:|---|
| compileSdk、targetSdk | 2 | 先升级编译平台，再验证新系统的布局与提醒权限后调整目标版本 |
| Gradle、AGP | 2 | 同步核对 JDK 与插件兼容范围，验证无缓存构建和签名任务 |
| Kotlin Android、Compose、序列化插件 | 3 | 与 KSP 一起验证生成代码和旧备份读取 |
| Hilt 插件、运行库、编译器 | 3 | 同步升级，确认应用启动和依赖注入 |
| Compose BOM、Hilt Navigation、Navigation、Activity、Core、Lifecycle 三个模块 | 8 | 验证答题翻页、草稿恢复和返回栈 |
| Room 插件、编译器、运行库、KTX、测试库 | 5 | 检查导出 schema 差异，逐版运行迁移测试 |
| WorkManager、协程、JSON 序列化 | 3 | 验证提醒排期与备份往返 |
| AndroidX Test JUnit、Runner、Truth | 3 | 对照 JVM 和设备测试报告，检查用例数与跳过数 |
