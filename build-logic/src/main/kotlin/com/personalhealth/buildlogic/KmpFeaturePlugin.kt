package com.personalhealth.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class KmpFeaturePlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("personalhealth.kmp.compose")

        extensions.configure<KotlinMultiplatformExtension> {
            sourceSets.getByName("commonMain").dependencies {
                implementation(project.project(":core:domain"))
                implementation(project.project(":core:designsystem"))
                implementation(project.project(":core:ui"))
            }
        }
    }
}
