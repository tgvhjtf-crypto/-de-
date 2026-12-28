import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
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

    sourceSets {
        getByName("main") {
            setRoot("src/migration")
            res.srcDir("src/main/res") // Original app name, icon and theme.
        }
        getByName("test").setRoot("src/migrationTest")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            signingConfig = if (hasKeystore) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}
