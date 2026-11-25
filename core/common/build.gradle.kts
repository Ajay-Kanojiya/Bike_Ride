plugins {
    alias(libs.plugins.bikeride.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.kotlinx.datetime)
        }
    }
}

android {
    namespace = "com.bikeride.core.common"
}
