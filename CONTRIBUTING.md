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

## 发布新版本

版本号在 `app/build.gradle.kts` 的 `versionName` / `versionCode`，当前 `0.1.0`。

**命名约定**：版本号只写语义化版本（`0.1.0`、`0.2.1`），**不要加 `-P0`、`-beta` 之类的阶段后缀**——tag、Release 标题、APK 文件名全部跟它走。发布流程：

1. **更新版本号**：改 `versionName` 与 `versionCode`（versionCode 必须递增）；
2. **核对 README**：徽章区的 `version` 与 `Tests` 数要与实际一致；
3. **构建与验证**：

   ```bash
   ./gradlew testDebugUnitTest        # 全部通过
   ./gradlew distReleaseApk           # 构建并复制到 dist/（需 keystore.properties）
   ```

   `distReleaseApk` 会调用 `assembleRelease`，把产物复制成
   `dist/moyun-academy-<versionName>-release.apk`——文件名由 `versionName` 自动生成，
   **不要手工重命名**。版本 `0.1.0` 得到的就是 `moyun-academy-0.1.0-release.apk`。

4. **提交并打 tag**：

   ```bash
   git add -A && git commit -m "chore(release): v<版本号>"
   git tag -a v<版本号> -m "v<版本号> 说明"
   git push origin main v<版本号>
   ```

5. **创建 GitHub Release 并上传 APK**（需要 [gh CLI](https://cli.github.com/) 已登录）：

   ```bash
   gh release create v<版本号> dist/moyun-academy-<版本号>-release.apk \
     --title "v<版本号>" --notes "更新内容……"
   ```

   > 上传约 25 MB 的 APK 在国内网络可能需要数分钟；超时可改用后台执行或分步 `gh release create` + `gh release upload`。

6. **更新 README「下载安装」章节**：该章节链接固定指向 `releases/latest`，通常无需改动；只有版本号明确写进文案时才需要同步。

### 注意

- tag 名格式 `v<versionName>`，与 `versionName` 保持一致（如 `0.1.0` → `v0.1.0`）；
- **不要提交 `dist/` 下的 APK 到 Git**（`.gitignore` 已排除），安装包只放 Release；
- Release 附件名保持 `moyun-academy-<versionName>-release.apk`，方便下载者识别。
