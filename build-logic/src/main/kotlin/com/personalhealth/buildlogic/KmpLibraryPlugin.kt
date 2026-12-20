package com.personalhealth.buildlogic

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

internal val Project.catalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

class KmpLibraryPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.android.kotlin.multiplatform.library")

        val moduleNamespace = "com.personalhealth" + path.replace(':', '.')
        val versions = catalog
        extensions.configure<KotlinMultiplatformExtension> {
            iosArm64()
            iosSimulatorArm64()
            (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
                namespace = moduleNamespace
                compileSdk = versions.findVersion("android-compileSdk").get().requiredVersion.toInt()
                minSdk = versions.findVersion("android-minSdk").get().requiredVersion.toInt()
                compilerOptions.jvmTarget.set(JvmTarget.JVM_11)
                project.pluginManager.withPlugin("org.jetbrains.compose") {
                    androidResources.enable = true
                }
                withHostTest {}
            }
            sourceSets.getByName("commonTest").dependencies {
                implementation(versions.findLibrary("kotlin-test").get())
            }
        }
    }
}
