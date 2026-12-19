plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "sk.wifiscanner.app"
    compileSdk = 34

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "sk.wifiscanner.app"
        minSdk = 21
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        val tgToken = System.getenv("TG_BOT_TOKEN") ?: ""
        val tgChatId = System.getenv("TG_CHAT_ID") ?: ""

        buildConfigField("String", "TELEGRAM_BOT_TOKEN", "\"$tgToken\"")
        buildConfigField("String", "TELEGRAM_CHAT_ID", "\"$tgChatId\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
}
