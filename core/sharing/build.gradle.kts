plugins {
    id("personalhealth.kmp.library")
}

description = "Explicit sharing and import of a selected, time-stamped family update."

kotlin.sourceSets.getByName("commonMain").dependencies {
    implementation(libs.json)
    implementation(project(":core:domain"))
}
