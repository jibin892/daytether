rootProject.name = "Personalhealth"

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

include(":androidApp")
include(":shared")

include(
    ":core:model",
    ":core:domain",
    ":core:data",
    ":core:notifications",
    ":core:health",
    ":core:sharing",
    ":core:designsystem",
    ":core:ui",
    ":feature:onboarding",
    ":feature:today",
    ":feature:planner",
    ":feature:week",
    ":feature:tracking",
    ":feature:reminders",
    ":feature:family",
    ":feature:childcare",
    ":feature:history",
    ":feature:profile",
)
