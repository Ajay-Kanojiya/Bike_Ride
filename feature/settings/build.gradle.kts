plugins {
    alias(libs.plugins.bikeride.kmp.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
            implementation(projects.core.model)
            implementation(projects.core.auth)
            implementation(projects.core.network)
            implementation(projects.core.designsystem)
        }
    }
}

android {
    namespace = "com.bikeride.feature.settings"
}
