rootProject.name = "BikeRide"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":composeApp")

// Core infrastructure modules
include(":core:common")
include(":core:model")
include(":core:designsystem")
include(":core:network")
include(":core:database")
include(":core:datastore")
include(":core:auth")
include(":core:location")
include(":core:maps")
include(":core:realtime")

// Isolated vertical feature modules
include(":feature:onboarding")
include(":feature:auth")
include(":feature:profile")
include(":feature:kyc")
include(":feature:home")
include(":feature:host-ride")
include(":feature:ride-now")
include(":feature:active-ride")
include(":feature:settings")
