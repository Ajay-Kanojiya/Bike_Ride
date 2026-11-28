plugins {
    alias(libs.plugins.bikeride.kmp.library)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(projects.core.common)
            implementation(projects.core.model)
            implementation(projects.core.network)
            implementation(libs.koin.core)
        }
        androidMain.dependencies {
            implementation(libs.google.maps.compose)
            implementation(libs.kotlinx.coroutines.play.services)
            // OpenStreetMap renderer: automatic fallback when Google Maps isn't available.
            implementation(libs.osmdroid.android)
            implementation(libs.play.services.maps)
            implementation(libs.play.services.code.scanner)
            implementation(libs.zxing.core)
        }
    }
}

android {
    namespace = "com.bikeride.core.maps"
}
