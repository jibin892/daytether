plugins {
    id("personalhealth.kmp.library")
}

description = "Permission-aware Android and iOS access to device activity measurements."

kotlin.sourceSets.getByName("commonMain").dependencies {
    implementation(libs.json)
    implementation(project(":core:domain"))
}
