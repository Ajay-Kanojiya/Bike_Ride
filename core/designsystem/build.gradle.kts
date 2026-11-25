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
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(projects.core.common)
            implementation(projects.core.model)
        }
    }
}

android {
    namespace = "com.bikeride.core.designsystem"
}
