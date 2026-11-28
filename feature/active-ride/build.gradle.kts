plugins {
    alias(libs.plugins.bikeride.kmp.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
            implementation(projects.core.model)
            implementation(projects.core.network)
            implementation(projects.core.location)
            implementation(projects.core.maps)
            implementation(projects.core.designsystem)
            implementation(projects.core.datastore)
            implementation(projects.core.realtime)
        }
    }
}

android {
    namespace = "com.bikeride.feature.activeride"
}
