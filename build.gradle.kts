// Top-level build file
// v2.5.0 — Version Catalog (gradle/libs.versions.toml): AGP 8.6.1 + Kotlin 2.2.21 (K2)
// Kotlin 2 K2 compiler: biên dịch nhanh hơn đáng kể — chuẩn hiện đại mới nhất

// v3.0.0 — Hilt 2.57.2 yêu cầu javapoet >= 1.11 (ClassName.canonicalName())
// nhưng AGP 8.6.1 khai báo javapoet 1.10.0 (runtime) — bản cũ đè lên trên
// classpath plugin và làm task hiltAggregateDepsDebug chết với
// NoSuchMethodError (issue google/dagger #3068, #4976). Ép bản 1.13.0 trên
// buildscript classpath — classloader của plugin ủy quyền parent-first nên
// mọi plugin (AGP + Hilt) đều dùng bản mới này.
buildscript {
    dependencies {
        classpath("com.squareup:javapoet:1.13.0")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.ksp) apply false
    // v2.4.0 — kotlinx.serialization cho DTO của nhà cung cấp online
    alias(libs.plugins.kotlin.serialization) apply false
    // v3.0.0 — Hilt DI (dagger 2.57.2, hỗ trợ KSP2 + Kotlin 2.2)
    alias(libs.plugins.hilt) apply false
}
