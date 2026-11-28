import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}
val resolvedMapsApiKey: String =
    localProps.getProperty("MAPS_API_KEY")
        ?: project.findProperty("MAPS_API_KEY")?.toString()
        ?: System.getenv("MAPS_API_KEY")
        ?: ""
// The app's Maps key ships inside the APK (anyone can extract it), so it must be a separate key restricted
// to this Android app + "Maps SDK for Android" only. Never reuse the backend's server key here.
run {
    val serverKey = rootProject.file("backend/.env").takeIf { it.exists() }?.readLines()
        ?.firstOrNull { it.startsWith("GOOGLE_MAPS_API_KEY=") }?.substringAfter("=")?.trim()
    if (!serverKey.isNullOrBlank() && serverKey == resolvedMapsApiKey.trim()) {
        logger.warn(
            "w: MAPS_API_KEY (Android, public inside the APK) is the same as the backend GOOGLE_MAPS_API_KEY. " +
                "Create a separate Android key restricted to com.bikeride.app + Maps SDK for Android.",
        )
    }
}
val resolvedApiBaseUrl: String =
    localProps.getProperty("API_BASE_URL")
        ?: project.findProperty("API_BASE_URL")?.toString()
        ?: System.getenv("API_BASE_URL")
        ?: "http://192.168.1.151:8000"
// Release builds talk to the deployed HTTPS API (e.g. https://13-234-10-20.sslip.io); falls back to API_BASE_URL.
val resolvedReleaseApiBaseUrl: String =
    localProps.getProperty("API_BASE_URL_RELEASE")
        ?: project.findProperty("API_BASE_URL_RELEASE")?.toString()
        ?: System.getenv("API_BASE_URL_RELEASE")
        ?: resolvedApiBaseUrl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            export(projects.core.model)
            export(projects.core.auth)
            export(projects.core.maps)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.materialIconsExtended)

            implementation(libs.androidx.navigation.compose)
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.kotlinx.serialization.json)

            implementation(projects.core.common)
            api(projects.core.model)
            implementation(projects.core.designsystem)
            api(projects.core.auth)
            implementation(projects.core.network)
            implementation(projects.core.database)
            implementation(projects.core.datastore)
            implementation(projects.core.location)
            api(projects.core.maps)

            implementation(projects.feature.onboarding)
            implementation(projects.feature.auth)
            implementation(projects.feature.profile)
            implementation(projects.feature.kyc)
            implementation(projects.feature.home)
            implementation(projects.feature.hostRide)
            implementation(projects.feature.rideNow)
            implementation(projects.feature.activeRide)
            implementation(projects.feature.settings)
        }

        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.koin.android)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.auth)
        }
    }
}

android {
    namespace = "com.bikeride.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.bikeride.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
        manifestPlaceholders["MAPS_API_KEY"] = resolvedMapsApiKey
        buildConfigField("String", "API_BASE_URL", "\"$resolvedApiBaseUrl\"")
    }

    buildTypes {
        getByName("release") {
            buildConfigField("String", "API_BASE_URL", "\"$resolvedReleaseApiBaseUrl\"")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
