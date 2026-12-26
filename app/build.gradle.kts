import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.yunduo.stretchbox"
    compileSdk = 36

    // 从 keystore.properties 读取签名配置（支持覆盖安装升级）
    val keystoreProps = File(rootProject.projectDir, "keystore.properties")
    val hasKeystore = keystoreProps.exists()

    signingConfigs {
        if (hasKeystore) {
            create("release") {
                val props = Properties().apply { keystoreProps.inputStream().use { load(it) } }
                storeType = props.getProperty("storeType") ?: "PKCS12"
                storeFile = File(rootProject.projectDir, props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
                // minSdk>=24 时 AGP 默认不启用 v1，部分系统/游戏空间校验需要，这里全部开启
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    defaultConfig {
applicationId = "com.yunduo.stretchbox"
minSdk = 30
targetSdk = 34
// 版本号 = 从 2025-01-01 起经过的秒数：每秒都在变大、只增不减，和文件名、编译序号都无关
// workflow 会先算好 BUILD_NUMBER，保证 APK、更新日志、Gitee 上的版本号一致
val buildNumber = System.getenv("BUILD_NUMBER")?.toLongOrNull() ?: (System.currentTimeMillis() / 1000L - 1735689600L)
versionCode = buildNumber.toInt()
versionName = "3.1.$buildNumber"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            val testRepo = if (System.getenv("GITHUB_ACTIONS") == "true")
                "https://maven-central.storage-download.googleapis.com/maven2"
            else "https://repo.maven.apache.org/maven2"
            it.systemProperty("robolectric.dependency.repo.url", testRepo)
            // 将测试框架的锁文件和缓存留在构建目录，兼容只读用户目录的 CI。
            it.systemProperty("user.home", rootProject.layout.buildDirectory.dir("test-home").get().asFile.apply { mkdirs() }.absolutePath)
            it.systemProperty("maven.repo.local", rootProject.layout.buildDirectory.dir("robolectric-m2").get().asFile.absolutePath)
        }
    }

    buildFeatures {
aidl = true
compose = true
    }
    compileOptions {
sourceCompatibility = JavaVersion.VERSION_17
targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasKeystore) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    packaging {
resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/**", "/META-INF/DEPENDENCIES", "/META-INF/LICENSE*", "/META-INF/NOTICE*", "/META-INF/*.version")
    }
}

// Kotlin 2.x：kotlinOptions 已移除，改用 compilerOptions
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// libadb-android 会传递依赖 bcprov-jdk15to18，和下面声明的 jdk18on 重复类，所以整体排除 jdk15to18 系列
// JVM 回归测试使用 Robolectric 的主机版 Conscrypt，避免加载 Android 专用 JNI。
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
}

configurations.all {
    exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcpkix-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcutil-jdk15to18")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation(files("libs/xposed-api-stub.jar"))
    // Xposed API 只在编译期使用：workflow 里用 javac 现编一个桩 jar，运行时由 LSPosed 提供真实类
    compileOnly(files("libs/xposed-api-stub.jar"))
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // 内置无线 ADB（libadb-android 通过 JitPack；上线前建议把 master-SNAPSHOT 换成固定的提交号或版本号）
    implementation("com.github.MuntashirAkon:libadb-android:master-SNAPSHOT")
    implementation("org.conscrypt:conscrypt-android:2.5.2")
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.78.1")

    implementation(platform("androidx.compose:compose-bom:2026.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")

    // 液态玻璃（Kyant0/AndroidLiquidGlass，Apache-2.0，与 GPL-3.0 兼容）
    implementation("io.github.kyant0:backdrop:1.0.6")
}
