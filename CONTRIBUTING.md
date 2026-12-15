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

若需在可信本机单独签名 Release，请在已忽略的本机路径配置 `keystore.properties`：

```properties
storeFile=keystore/your-release.jks
storePassword=******
keyAlias=your-alias
keyPassword=******
```

`keystore/`、`*.jks`、`keystore.properties` 均在 `.gitignore` 中，**切勿提交**。
缺少该文件时本地 Release APK 为未签名包。正式 GitHub Release 使用独立签名任务和 Actions Secrets。签名任务不 checkout 源码，也不运行仓库脚本。

## 内容与工具

- `app/src/main/assets/` — 知识点与卡片内容包（JSON）
- `tools/` — 内容生成、校验与审计脚本（`check_release.py` 为统一入口，`verify_all.py` 供复核可信讲义中的可执行示例）
- `docs/` — 设计与执行计划文档

## 提交规范

提交信息使用 `<type>(<scope>): <subject>`，例如 `feat(practice): 专项练习计入掌握度`。

## 发布新版本

版本号在 `app/build.gradle.kts` 的 `versionName` / `versionCode`，当前 `0.3.2`。

**命名约定**：版本号使用 `0.3.2` 这类语义化格式。tag、Release 与 APK 同版本。公开发布由 `.github/workflows/release.yml` 执行测试、签名、SHA-256 校验、构建证明，并在仓库启用的不可变 Release 机制下发布。

1. **更新版本号**：改 `versionName` 与 `versionCode`（versionCode 必须递增）；
2. **核对 README**：徽章区的 `version` 与 `Tests` 数要与实际一致；
3. **构建与验证**：

   ```bash
   python tools/check_release.py --base v0.3.1
   ./gradlew connectedDebugAndroidTest
   ```

   `distReleaseApk` 会调用 `assembleRelease`，把产物复制成
   `dist/moyun-academy-<versionName>-release.apk`——文件名由 `versionName` 自动生成，
   **不要手工重命名**。版本 `0.3.2` 得到的就是 `moyun-academy-0.3.2-release.apk`。

   发布前用上次发布的 tag 作为 `--base`，记录测试结果、APK SHA-256、签名验证、全新安装和旧版本覆盖升级结果。核对未解决的数据一致性问题与处理结论。内容改动必须保留原始卡片编号，手工抽检修改的题目与讲义。图解、讲义以 tools 下源文件为准。

4. **合并 PR 后发布**

   main 要求通过 PR 合并。单人维护期间无需其他人批准，合并前必须解决讨论并通过 `required`。它汇总 Android 构建、API 35 模拟器测试及所有讲义分组。合并后等待 main 的 Verify 在同一提交成功，再打标签。依赖升级按[维护记录](docs/lint.md)分组验收。

   ```bash
   git fetch origin main
   git tag -a v0.3.2 origin/main -m "v0.3.2"
   git push origin refs/tags/v0.3.2
   ```

5. **等待 CI 发布**：

   推送 tag 后，Release workflow 会独立签名、校验证书指纹、生成 SHA-256 文件与 provenance attestation，并创建 GitHub Release。不要手工上传 APK 或重复创建 Release。

   如果需要重跑已存在的 tag，在 GitHub Actions 里运行 `Signed release`，选择目标 tag 作为 workflow ref，并输入确认词 `release`。workflow 会从 tag 检出源码再构建。

6. **核验发布产物**：

   ```bash
   version=0.3.2
   gh release view v$version --json isImmutable,assets
   gh release download v$version -p 'moyun-academy-*-release.apk' -p SHA256SUMS
   sha256sum -c SHA256SUMS
   python tools/verify_release_signature.py moyun-academy-$version-release.apk
   gh attestation verify moyun-academy-$version-release.apk --source-ref refs/tags/v$version --source-digest "$(git rev-list -1 v$version)" \
     -R ltw1634823558/moyun-academy \
     --signer-workflow ltw1634823558/moyun-academy/.github/workflows/release.yml
   ```

   再将 APK 安装到真机，检查全新安装与旧版本覆盖升级。README「下载安装」链接固定指向 `releases/latest`，通常无需改动；只有版本号明确写进文案时才需要同步。

### 开源与签名

- 原创代码和项目撰写内容按 Apache-2.0 授权。提交者需拥有所提交代码、示例、文字和图像的许可权，并记录外部来源。
- 不要提交 keystore、密码、用户备份或本地构建产物。CI 签名密钥仅保存在 Actions Secrets。
- Release workflow 固定校验证书 SHA-256 `476b364714617b44cd01b78a663e7e0f3b130d34d9e96d702082c2dad1f9db97` 并生成 provenance attestation。

### 注意

- tag 名格式 `v<versionName>`，与 `versionName` 保持一致（如 `0.1.0` → `v0.1.0`）；
- **不要提交 `dist/` 下的 APK 到 Git**（`.gitignore` 已排除），安装包只放 Release；
- Release 附件名保持 `moyun-academy-<versionName>-release.apk`，方便下载者识别。
