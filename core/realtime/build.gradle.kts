plugins {
    alias(libs.plugins.bikeride.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
            api(projects.core.model)
        }
        androidMain.dependencies {
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.database)
            implementation(libs.kotlinx.coroutines.play.services)
        }
    }
}

android {
    namespace = "com.bikeride.core.realtime"
}
