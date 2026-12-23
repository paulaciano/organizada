plugins {
    alias(libs.plugins.android.application) apply false
    // Not applied (AGP compiles Kotlin itself): it only sets the Kotlin version AGP uses.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
