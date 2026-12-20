plugins {
    `kotlin-dsl`
}

group = "com.personalhealth.buildlogic"

dependencies {
    compileOnly(libs.gradlePlugin.android)
    compileOnly(libs.gradlePlugin.kotlin)
}

gradlePlugin {
    plugins {
        register("kmpLibrary") {
            id = "personalhealth.kmp.library"
            implementationClass = "com.personalhealth.buildlogic.KmpLibraryPlugin"
        }
        register("kmpCompose") {
            id = "personalhealth.kmp.compose"
            implementationClass = "com.personalhealth.buildlogic.KmpComposePlugin"
        }
        register("kmpFeature") {
            id = "personalhealth.kmp.feature"
            implementationClass = "com.personalhealth.buildlogic.KmpFeaturePlugin"
        }
    }
}
