plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "cn.hkwl1.schoolassistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "cn.hkwl1.schoolassistant"
        minSdk = 26
        targetSdk = 34
        versionCode = 7
        versionName = "1.2.4"

        // 分享方案开关：
        //   offline（默认）= 离线长分享码 CP1:…，不依赖任何服务器
        //   server        = 8 位短编号 + 短链接二维码，需要自己的服务端（见 server/）
        // 编译时用 -PshareMode=server 切换，不传就是 offline
        val shareMode = (project.findProperty("shareMode") as String?)?.lowercase() ?: "offline"
        // 方案二的服务地址，可用 -PshareBase=https://域名/前缀 覆盖
        val shareBase = (project.findProperty("shareBase") as String?)
            ?: "https://school.hkwl1.cn/campus"

        buildConfigField("String", "SHARE_MODE", "\"$shareMode\"")
        buildConfigField("String", "SHARE_BASE", "\"$shareBase\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 用 debug 签名，保证 release 包也能直接装；debuggable 由 release 默认为 false
            signingConfig = signingConfigs.getByName("debug")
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
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
}
