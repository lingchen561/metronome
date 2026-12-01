// ============================================================
// 项目级设置：插件仓库、依赖仓库、模块声明
// 只用 google() + mavenCentral()，不需要任何私有仓库或镜像
// ============================================================
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Metronome"
include(":app")
