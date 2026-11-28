plugins {
    alias(libs.plugins.bikeride.kmp.library)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.ui)
            implementation(projects.core.common)
            implementation(projects.core.model)
            implementation(libs.koin.core)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.play.services.location)
            implementation(libs.kotlinx.coroutines.play.services)
        }
    }
}

android {
    namespace = "com.bikeride.core.location"
}
