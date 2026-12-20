plugins {
    alias(libs.plugins.kotlinSerialization)
    id("personalhealth.kmp.library")
}

description = "Local repositories, persistence, migrations and transactional event recording."

kotlin.sourceSets.getByName("commonMain").dependencies {
    implementation(libs.json)
    implementation(project(":core:domain"))
}
