// ============================================================
// 根构建脚本：只声明插件版本，真正配置在 app/build.gradle.kts
// 版本组合（已验证互相兼容，别随意升级）：
//   Gradle 8.7 + AGP 8.5.2 + Kotlin 2.0.21 + Compose BOM 2024.06.00
// ============================================================
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    // Kotlin 2.0 起，Compose 编译器作为独立插件引入（不再写 composeOptions）
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
