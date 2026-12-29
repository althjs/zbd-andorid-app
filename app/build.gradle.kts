import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val fb = Properties().apply {
    val f = rootProject.file("firebase.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun fbv(k: String) = (fb.getProperty(k) ?: "").replace("\"", "")

android {
    namespace = "kr.zbd.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "kr.zbd.android"
        minSdk = 24
        targetSdk = 36
        versionCode = 63
        versionName = "1.3.28"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        
        // 벡터 드로어블 지원
        vectorDrawables.useSupportLibrary = true
        
        // 리소스 구성 최적화
        androidResources { localeFilters += setOf("ko", "en") }
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${fbv("FIREBASE_PROJECT_ID")}\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"${fbv("FIREBASE_APP_ID")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${fbv("FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${fbv("FIREBASE_SENDER_ID")}\"")
    }

    signingConfigs {
        create("release") {
            storeFile = file("../keys/release.keystore")
            storePassword = "1duftlagl!"
            keyAlias = "release"
            keyPassword = "1duftlagl!"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            
            // 릴리스 빌드 최적화
            isDebuggable = false
            isJniDebuggable = false
            isPseudoLocalesEnabled = false
        }
    }
    
    // 앱 번들 설정
    bundle {
        language {
            enableSplit = false
        }
        density {
            enableSplit = true
        }
        abi {
            enableSplit = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("com.github.bumptech.glide:glide:4.16.0")
    implementation("com.github.chrisbanes:PhotoView:2.3.0")
    implementation("androidx.webkit:webkit:1.14.0") // 화면이 뜨기 전에 넣는 스크립트(내려받기 잡기)
    implementation("androidx.browser:browser:1.7.0") // Chrome Custom Tabs
    implementation("com.google.firebase:firebase-messaging:24.0.3") // 앱 푸시(FCM)
    implementation("com.android.installreferrer:installreferrer:2.2")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
