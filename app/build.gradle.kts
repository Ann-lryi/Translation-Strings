plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // v2.3.0 — Room cho bộ nhớ dịch (Translation Memory) — cache bền vững
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.zai.apktranslator"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.zai.apktranslator"
        minSdk = 24
        targetSdk = 34
        versionCode = 16
        versionName = "2.2.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Chuyển Task (Google Play services) sang coroutine await()
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // ML Kit On-Device Translation: AI dich offline, mien phi, khong can API key
    implementation("com.google.mlkit:translate:17.0.3")

    // v2.2.0 — ML Kit Language Identification: AI tu nhan dien ngon ngu
    // (tuy chon "Tu dong" cho ngon ngu nguon — khong phai doan thu cong)
    implementation("com.google.mlkit:language-id:17.0.6")

    // v2.0.0 — Dich truc tiep file APK:
    // ARSCLib: doc/ghi resources.arsc + binary XML (string/array/plurals)
    implementation("io.github.reandroid:ARSCLib:1.4.0")
    // apksig: ky lai APK theo chuan Google (v2/v3, v1 khi minSdk<24)
    implementation("com.android.tools.build:apksig:8.5.0")

    // v2.3.0 — ROOM: bộ nhớ dịch (Translation Memory) lưu bản dịch theo
    // hash(văn bản gốc + cặp ngôn ngữ) — tái sử dụng giữa các phiên bản APK
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // v2.3.0 — WORKMANAGER: dich trong nen voi thong bao tien trinh + ETA
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // v1.6.0: unit test chay tren JVM (khong can thiet bi/emulator) — logic
    // dich/escape aapt/cong QA duoc khoa bang 52 test trong CI
    // v1.8.0: + RepackSafetyTest (an toan dong goi) — workflow CI thuc su chay
    // `gradle test` truoc khi dong goi APK
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
}
