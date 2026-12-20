package com.personalhealth.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class KmpComposePlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("personalhealth.kmp.library")
        pluginManager.apply("org.jetbrains.compose")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        val libraries = catalog
        extensions.configure<KotlinMultiplatformExtension> {
            sourceSets.getByName("commonMain").dependencies {
                implementation(libraries.findLibrary("compose-runtime").get())
                implementation(libraries.findLibrary("compose-foundation").get())
                implementation(libraries.findLibrary("compose-ui").get())
                implementation(libraries.findLibrary("compose-material3").get())
                implementation(libraries.findLibrary("compose-components-resources").get())
            }
        }
    }
}
