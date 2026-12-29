// Top-level build file
// v2.4.0 — Version Catalog (gradle/libs.versions.toml): AGP 8.6.1 + Kotlin 2.0.21 (K2)
// Kotlin 2 K2 compiler: biên dịch nhanh hơn đáng kể — chuẩn hiện đại mới nhất
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.ksp) apply false
    // v2.4.0 — kotlinx.serialization cho DTO của nhà cung cấp online
    alias(libs.plugins.kotlin.serialization) apply false
}
