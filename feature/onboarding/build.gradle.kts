plugins {
    alias(libs.plugins.bikeride.kmp.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
            implementation(projects.core.datastore)
            implementation(projects.core.designsystem)
        }
    }
}

android {
    namespace = "com.bikeride.feature.onboarding"
}
