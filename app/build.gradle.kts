import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    // v2.3.0 — Room cho bộ nhớ dịch (Translation Memory) — cache bền vững
    alias(libs.plugins.ksp)
    // v2.4.0 — kotlinx.serialization: JSON chuẩn hiện đại (học từ playtranslate)
    alias(libs.plugins.kotlin.serialization)
    // v3.0.0 — Hilt DI: plugin gom đồ thị phụ thuộc compile-time (cùng KSP)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.zai.apktranslator"
    // v2.4.0 — compileSdk 35 (Android 15, SDK mới nhất AGP 8.6 hỗ trợ với Gradle 8.7)
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zai.apktranslator"
        minSdk = 24
        // v3.0.0 — targetSdk 35 (Android 15): hệ thống ÉP edge-to-edge cho
        // mọi app nhắm API 35+ — status/navigation bar trong suốt, nội dung
        // vẽ tràn ra sau. Đã xử lý chuẩn: App.kt wire ui/EdgeToEdge.kt cho
        // MỌI màn hình tại một chỗ (padding insets thanh hệ thống + bàn phím
        // IME trên android.R.id.content, máy cũ không đổi); adjustResize chết
        // khi edge-to-edge nên thay bằng IME insets.
        targetSdk = 35
        // v3.1.0 — bump version: push main là release workflow tự tạo Release v3.1.0
        versionCode = 22
        versionName = "3.1.0"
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
    lint {
        abortOnError = false
    }
}

// v2.5.0 — DSL compilerOptions chuẩn hiện đại (thay kotlinOptions bị
// deprecated từ Kotlin 2.x)
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// v2.5.0 — toàn bộ dependency dùng Version Catalog (libs.*): một nguồn sự thật
dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    implementation(libs.kotlinx.coroutines.android)
    // Chuyển Task (Google Play services) sang coroutine await()
    implementation(libs.kotlinx.coroutines.play.services)

    // ML Kit On-Device Translation: AI dich offline, mien phi, khong can API key
    // v2.5.0 — exclude okhttp 3.0.0 cổ mà ML Kit kéo theo: khi app dùng
    // okhttp-android 5.x (module khác tên nên Gradle không tự gộp) thì 2 bản
    // okhttp cùng tồn tại → checkDebugDuplicateClasses chặn đóng gói APK.
    // Lớp okhttp3 vẫn có đầy đủ từ okhttp-android 5.3.2 nên ML Kit chạy bình thường.
    implementation(libs.mlkit.translate) {
        exclude(group = "com.squareup.okhttp3", module = "okhttp")
    }

    // v2.2.0 — ML Kit Language Identification: AI tu nhan dien ngon ngu
    // (tuy chon "Tu dong" cho ngon ngu nguon — khong phai doan thu cong)
    implementation(libs.mlkit.language.id)

    // v2.0.0 — Dich truc tiep file APK:
    // ARSCLib: doc/ghi resources.arsc + binary XML (string/array/plurals)
    implementation(libs.arsclib)
    // apksig: ky lai APK theo chuan Google (v2/v3, v1 khi minSdk<24)
    implementation(libs.apksig)

    // v2.3.0 — ROOM: bộ nhớ dịch (Translation Memory) lưu bản dịch theo
    // hash(văn bản gốc + cặp ngôn ngữ) — tái sử dụng giữa các phiên bản APK.
    // v2.5.0 hotfix — Room 2.7.2: Room 2.6.1 chỉ chạy được KSP1, còn KSP 2.3.0
    // là KSP2-only (KSP1 đã gỡ khỏi chế độ compiler plugin) — Google thêm
    // hỗ trợ KSP2 cho Room từ 2.7.0.
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // v2.3.0 — WORKMANAGER: dich trong nen voi thong bao tien trinh + ETA
    implementation(libs.androidx.work.runtime.ktx)

    // v2.5.0 — OKHTTP 5.3.2 (artifact "okhttp-android" — chuẩn Android từ
    // dòng 5.x; bản mới nhất chạy được compileSdk 35: 5.4.0 cần 36, 5.5.x
    // cần 37) + KOTLINX.SERIALIZATION 1.9.0: nhà cung cấp online học từ
    // playtranslate (Lingva miễn phí + endpoint OpenAI-compatible: OpenAI/
    // Gemini/DeepSeek/Groq/OpenRouter/Ollama — chỉ đổi URL + key + model)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    // v3.0.0 — AI TRÊN THIẾT BẠI: Google AI Edge LLM Inference (MediaPipe
    // tasks-genai) — chạy LLM thật (Gemma 3 1B .task, ~530 MB) nguyên trong
    // máy: chất lượng cao hơn ML Kit, KHÔNG cần mạng, KHÔNG gửi dữ liệu đi.
    // AAR khai báo minSdk 28 (JNI native API 28) — app minSdk 24 nên manifest
    // dùng tools:overrideLibrary; code chạy thật được guard API 31+ và nguồn
    // dịch tự ẩn trên máy cũ (không chết gì cả).
    implementation(libs.tasks.genai)

    // v3.0.0 — HILT DI: runtime + bộ xử lý KSP sinh Hilt components lúc
    // compile (App.kt @HiltAndroidApp, SettingsActivity @AndroidEntryPoint,
    // di/AppModule.kt cung cấp singleton dùng chung).
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // v2.4.0 — DATASTORE PREFERENCES: lưu cài đặt backend chuẩn hiện đại
    // (thay SharedPreferences kiểu cũ — Flow-first, an toàn coroutine)
    implementation(libs.androidx.datastore.preferences)

    // v1.6.0: unit test chay tren JVM (khong can thiet bi/emulator) — logic
    // dich/escape aapt/cong QA duoc khoa bang 61 test trong CI
    // v1.8.0: + RepackSafetyTest (an toan dong goi) — workflow CI thuc su chay
    // `gradle test` truoc khi dong goi APK
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
    // v2.4.0 — coroutines-test: runTest cho unit test bất đồng bộ chuẩn hiện đại
    testImplementation(libs.kotlinx.coroutines.test)
    // v2.4.0 — MockWebServer (artifact compat vẫn kèm OkHttp 5.x): test nhà
    // cung cấp online KHÔNG cần internet
    testImplementation(libs.okhttp.mockwebserver)
}
