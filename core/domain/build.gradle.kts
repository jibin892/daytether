plugins {
    id("personalhealth.kmp.library")
}

description = "Use cases, scheduling rules and ports for local storage and platform capabilities."

kotlin.sourceSets.getByName("commonMain").dependencies {
    api(libs.datetime)
    api(project(":core:model"))
}
