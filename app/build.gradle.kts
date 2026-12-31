plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.qishui.watch"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.qishui.watch"
        minSdk = 30
        targetSdk = 34
        versionCode = 14
        versionName = "0.9.0-lx-direct"

        // 强制仅打包 32 位 armeabi-v7a，杜绝 64 位库混入
        ndk {
            abiFilters += listOf("armeabi-v7a")
        }
    }

    signingConfigs {
        create("release") {
            val envKeystorePath = System.getenv("RELEASE_KEYSTORE_PATH")
            val resolvedStoreFile = if (!envKeystorePath.isNullOrBlank() && file(envKeystorePath).exists()) {
                file(envKeystorePath)
            } else {
                file("signing/qishui-watch.jks")
            }
            storeFile = resolvedStoreFile
            storePassword = System.getenv("RELEASE_STORE_PASSWORD")?.takeIf { it.isNotBlank() } ?: "qishui_watch_2026"
            keyAlias = System.getenv("RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "qishui_watch"
            keyPassword = System.getenv("RELEASE_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: "qishui_watch_2026"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 使用永久固定签名（SHA-256 前缀 9E0895216A7D），直接覆盖升级免卸载
            signingConfig = signingConfigs.getByName("release")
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
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Compose UI + Foundation + Animation + Wear OS Material 3 Expressive (MD3 1.6.0)
    implementation("androidx.compose.ui:ui:1.7.5")
    implementation("androidx.compose.foundation:foundation:1.7.5")
    implementation("androidx.compose.animation:animation:1.7.5")
    implementation("androidx.wear.compose:compose-foundation:1.6.0")
    implementation("androidx.wear.compose:compose-material3:1.6.0")

    // Media3 ExoPlayer + DataSource + MediaSessionService（纯 JVM，原生直连 HTTP/HTTPS + 零 Offload 防静音）
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-datasource:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")

    // OkHttp 4.12（纯 JVM 零 .so，与 lx-music-compose 一致驱动 lx.request：HTTP/2 + 跨协议跳转 + 系统代理 + GZIP）
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // QuickJS Android Wrapper（兼容落雪音乐 v2.x 自定义 .js 音源，自带 32 位 armeabi-v7a）
    implementation("wang.harlon.quickjs:wrapper-android:3.2.3")

    // 纯 Java 原生二维码生成库（无 WebView，无额外 .so）
    implementation("com.google.zxing:core:3.5.3")
}
