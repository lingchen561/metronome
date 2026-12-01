// ============================================================
// 模块级构建脚本（app 模块）
// 这个 App 只做一件事：打拍子。所以依赖刻意压到最少 ——
// 没有网络库、没有第三方音频库、没有广告 SDK。
// ============================================================
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.lingchen561.metronome"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.lingchen561.metronome"
        minSdk = 26          // Android 8.0 起，覆盖 99% 在用机型（自适应图标也从这版开始）
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // ============================================================
    // 固定调试签名
    //
    // 默认情况下 AGP 会用 ~/.android/debug.keystore，而云端构建每次都是全新环境，
    // 会重新生成一份随机证书 → 两次构建签名不同 → 手机覆盖安装报
    // INSTALL_FAILED_UPDATE_INCOMPATIBLE，只能卸载重装（数据丢失）。
    //
    // 这里改用仓库里这份固定证书（keystore/debug.p12），保证每次构建签名一致。
    // 密码是 android 这类公开惯例值 —— debug 签名本来就只用于测试，不是安全凭据。
    //
    // ⚠️ 以后要上应用商店时，必须另外生成 release 签名，那份【绝不能】提交到仓库。
    // ============================================================
    signingConfigs {
        getByName("debug") {
            storeFile = file("keystore/debug.p12")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            storeType = "PKCS12"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
        // release 包默认不签名。要出正式包，按《打包与安装指南》里的签名步骤配置
        release {
            isMinifyEnabled = false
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
        // 关闭 BuildConfig 生成，进一步减小体积（本项目没用到）
        buildConfig = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.0")

    // Compose 统一用 BOM 管版本，下面三项不写版本号
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // 基础图标集（齿轮等常用图标）。只含几十个图标，体积几十 KB
    implementation("androidx.compose.material:material-icons-core")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
