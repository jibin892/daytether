import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    androidTestImplementation(libs.androidx.testRunner)
    androidTestImplementation(libs.junit)
    implementation(project(":shared"))
    implementation(project(":core:model"))
    implementation(project(":core:notifications"))
    implementation(project(":core:health"))
    implementation(libs.androidx.foundation)

    implementation(libs.compose.foundation)
    implementation(libs.play.app.update)
    constraints {
        implementation(libs.androidx.fragment) {
            because("Activity result callbacks require a compatible transitive Fragment library")
        }
    }
    implementation(libs.androidx.window)
    implementation(libs.androidx.activity.compose)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    sourceSets.getByName("androidTest").kotlin.srcDir("../shared/src/testFixtures/kotlin")
    namespace = "com.personalhealth"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.personalhealth.daytether"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 12
        versionName = "1.12"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    val signingFile = rootProject.file("jks/release-signing.properties")
    if (signingFile.isFile) {
        val keys = Properties().apply { signingFile.inputStream().use { load(it) } }
        signingConfigs.create("upload") {
            storeFile = signingFile.resolveSibling(keys.getProperty("storeFile"))
            storeType = "JKS"
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }
    buildTypes {
        // Keep automated device tests separate from the installed user's plan.
        if (providers.gradleProperty("isolatedUiTests").orNull == "true") {
            getByName("debug") { applicationIdSuffix = ".uitest" }
        }
        release {
            signingConfig = signingConfigs.findByName("upload")
            isMinifyEnabled = true
            isShrinkResources = true
            ndk.debugSymbolLevel = "FULL"
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}
