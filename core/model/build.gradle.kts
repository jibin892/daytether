plugins {
    alias(libs.plugins.kotlinSerialization)
    id("personalhealth.kmp.library")
}

description = "Identifiers, people, routine definitions, occurrences and recorded events."

kotlin.sourceSets.getByName("commonMain").dependencies {
    implementation(libs.json)
}
