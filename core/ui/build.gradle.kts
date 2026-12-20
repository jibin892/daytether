plugins {
    id("personalhealth.kmp.compose")
}

description = "Reusable accessible controls, form fields and common screen states."

kotlin.sourceSets.getByName("commonMain").dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:domain"))
    implementation(libs.json)
}
