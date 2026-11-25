plugins {
    `kotlin-dsl`
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.compose.compiler.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("kmpLibrary") {
            id = "bikeride.kmp.library"
            implementationClass = "com.bikeride.buildlogic.KmpLibraryConventionPlugin"
        }
        register("kmpFeature") {
            id = "bikeride.kmp.feature"
            implementationClass = "com.bikeride.buildlogic.KmpFeatureConventionPlugin"
        }
    }
}
