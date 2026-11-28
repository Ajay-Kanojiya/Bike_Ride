plugins {
    alias(libs.plugins.bikeride.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.koin.core)
        }
    }
}

android {
    namespace = "com.bikeride.core.datastore"
}
