plugins {
    id("com.android.application") version "8.13.0" apply false
    id("org.jetbrains.kotlin.android") version "2.3.10" apply false
    // Kotlin 2.x 起 Compose 编译器是独立插件，版本号与 Kotlin 一致
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.10" apply false
}
