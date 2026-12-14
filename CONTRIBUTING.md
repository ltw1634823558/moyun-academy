# 参与贡献

本项目是单机离线的 Android 学习应用，代码与内容数据同仓库维护。

## 环境要求

- Android Studio（JDK **17 或 21**，不要用 Java 25）
- Android SDK Platform 35
- Gradle 由仓库自带 wrapper 提供，无需单独安装

> 运行 `./gradlew` 前请在 Android Studio 的 *Settings → Build → Build Tools → Gradle JDK* 中选择 17/21。
> 本机路径请写在用户级 `~/.gradle/gradle.properties`，不要提交到仓库。

## 构建与测试

```bash
./gradlew assembleDebug        # 构建 debug APK
./gradlew testDebugUnitTest    # 运行 JVM 单元测试
./gradlew lint                 # 静态检查
```

## release 签名（可选）

仓库不含任何签名材料。若要构建 release 包，本地新建 `keystore.properties`：

```properties
storeFile=keystore/your-release.jks
storePassword=******
keyAlias=your-alias
keyPassword=******
```

`keystore/`、`*.jks`、`keystore.properties` 均在 `.gitignore` 中，**切勿提交**。
缺少该文件时 release 构建会退回未签名模式，不影响日常开发。

## 内容与工具

- `app/src/main/assets/` — 知识点与卡片内容包（JSON）
- `tools/` — 内容生成、校验与审计脚本（`verify_all.py` 为总闸门）
- `docs/` — 设计与执行计划文档

## 提交规范

提交信息使用 `<type>(<scope>): <subject>`，例如 `feat(practice): 专项练习计入掌握度`。
