plugins {
    id("personalhealth.kmp.library")
}

description = "Android and iOS reminder scheduling, permissions and notification actions."

kotlin.sourceSets.getByName("commonMain").dependencies {
    implementation(libs.json)
    implementation(project(":core:domain"))
}
