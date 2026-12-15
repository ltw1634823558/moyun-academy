import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.google.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// release 签名：有 keystore.properties 就启用，没有则退回未签名（不阻断日常开发）
val keystorePropsFile = rootProject.file("keystore.properties")
val useLocalReleaseSigning = providers.gradleProperty("useLocalReleaseSigning").orElse("true").get().toBoolean()
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists() && useLocalReleaseSigning) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.moyun.academy"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.moyun.academy"
        minSdk = 26          // 第 14 节 / Q5：minSdk 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.3.1"
        val releaseFingerprint = rootProject.file("signing/release-cert.sha256").readText().trim()
        require(releaseFingerprint.matches(Regex("[0-9a-f]{64}"))) { "Invalid release certificate SHA-256" }
        buildConfigField("String", "RELEASE_CERT_SHA256", "\"$releaseFingerprint\"")
        buildConfigField("String", "PROJECT_LICENSE", "\"Apache-2.0\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (keystorePropsFile.exists() && useLocalReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            if (keystorePropsFile.exists() && useLocalReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Room：导出 schema 到源码目录，便于迁移审计与测试（第 16.4 节）
    room {
        schemaDirectory("$projectDir/schemas")
    }

    // 迁移测试：Room 的 MigrationTestHelper 从 assets 读取导出的 schema
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}


// 发布包命名统一为 moyun-academy-<versionName>-release.apk（不带阶段后缀），
// 供 GitHub Release 上传。./gradlew distReleaseApk 构建并复制产物到 dist/。
// versionName 改了输出名跟着变，无需手动改名。
val distDir = rootProject.file("dist")

tasks.register<Copy>("distReleaseApk") {
    group = "distribution"
    description = "构建 release 并复制 APK 到 dist/，命名为 moyun-academy-<版本>-release.apk"
    from(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
    into(distDir)
    rename { "moyun-academy-${android.defaultConfig.versionName}-release.apk" }
    dependsOn("assembleRelease")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)


    // 每日复习提醒（WorkManager）
    implementation(libs.androidx.work.runtime)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.core)

    // 迁移测试（P3）：v1 schema 建库 → 跑 Migration → 校验 schema 与索引
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.room.testing)
}

/**
 * 内容包是 JVM 单测的输入数据：ContentValidator / ShippedContentTest / ContentLibraryGateTest
 * 都直接读 src/main/assets/content 下的 JSON。
 *
 * Gradle 默认只把 Kotlin 源码与依赖当作测试任务的输入，改动 assets 里的 JSON 不会让
 * testDebugUnitTest 重新执行（会被判定 UP-TO-DATE），导致「改了内容但测试还是旧结果」。
 * 这里把 assets 声明为输入，任何内容包改动都会触发重跑——这是内容闸门可信的前提。
 */
tasks.register("writeReleaseRuntimeCoordinates") {
    doLast {
        val artifacts = configurations.getByName("releaseRuntimeClasspath")
            .resolvedConfiguration.resolvedArtifacts
        val coordinates = artifacts.map {
            val id = it.moduleVersion.id
            listOf(id.group, id.name, id.version).joinToString("\t")
        }.distinct().sorted()
        val report = layout.buildDirectory.file("release-runtime-coordinates.txt").get().asFile
        report.parentFile.mkdirs()
        report.writeText(
            coordinates.joinToString("\n", postfix = "\n")
        )
    }
}

tasks.withType<Test>().configureEach {
    // 内容包：ContentValidator / ShippedContentTest / ContentLibraryGateTest 直接读这些 JSON
    inputs.dir(layout.projectDirectory.dir("src/main/assets"))
        .withPropertyName("contentAssets")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // 美术资源声明已移除：drawable-nodpi 目录随 D 模块（BOSS 立绘 / 卡池 Banner / 名士立绘）
    // 一起删除，ArtManifestTest 亦已移除。Gradle 对不存在的输入目录会直接判定任务配置失败。
}
