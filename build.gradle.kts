// 顶层构建文件：仅声明插件版本，不在此处 apply。
// 所有插件通过 version catalog (gradle/libs.versions.toml) 统一管理版本。
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.google.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.google.hilt) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
