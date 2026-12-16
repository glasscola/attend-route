plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.attendroute"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.attendroute.mobile"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        // 버전 이름은 V4, V5, V6…(2026-12-15 사용자). 올릴 때 versionCode도 같은 숫자로.
        versionName = "V7"
    }

    signingConfigs {
        // 정식 키 파일은 저장소 밖에 둔다(경로는 비공개 기록에만).
        // 경로와 비밀번호는 환경 변수로만 받는다. 파일·저장소·인수인계에 비밀번호를 적지 않는다.
        val store = System.getenv("ATTENDROUTE_KEYSTORE")
        val pass = System.getenv("ATTENDROUTE_KEY_PASSWORD")
        if (!store.isNullOrBlank() && !pass.isNullOrBlank() && file(store).exists()) {
            create("release") {
                storeFile = file(store)
                storePassword = pass
                keyAlias = "attendroute"
                keyPassword = pass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 환경 변수가 있으면 정식 키, 없으면 실기기 시험용 디버그 키로 서명한다
            // (이미 설치된 시험 앱은 디버그 키라 정식 키 APK로는 덮어쓸 수 없다).
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // 실기기 검증용 시험판: -Pverify 로 빌드하면 설치된 정식 앱을 덮어쓰지 않게 패키지 이름을 바꾼다.
            if (project.hasProperty("verify")) {
                applicationIdSuffix = ".verify"
                versionNameSuffix = "-verify"
                // 시험판만: 저장된 등록 값을 adb로 꺼내 보려고. 정식판은 그대로.
                isDebuggable = true
            }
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
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.browser:browser:1.4.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    testImplementation("junit:junit:4.13.2")
}
