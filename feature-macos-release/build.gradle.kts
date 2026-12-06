@file:Suppress("unused")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    @Suppress("DEPRECATION")
    androidLibrary {
        namespace = "com.composeship.feature.macosrelease"
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }

    jvm()

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "featureMacosRelease"
            isStatic = true
        }
    }

    js {
        browser()
    }

    wasmJs {
        browser()
    }

    sourceSets {
        @Suppress("DEPRECATION")
        val commonMain by getting {
            dependencies {
                implementation(project(":core"))
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(
                    compose.materialIconsExtended,
                )
                implementation(compose.components.resources)
                implementation(
                    libs.androidx.lifecycle.viewmodelCompose,
                )
                implementation(
                    libs.androidx.lifecycle.runtimeCompose,
                )
                implementation(libs.ktor.client.core)
                implementation(
                    libs.ktor.client.content.negotiation,
                )
                implementation(
                    libs.ktor.serialization.kotlinx.json,
                )
                implementation(
                    libs.kotlinx.serialization.json,
                )
            }
        }

        @Suppress("DEPRECATION")
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }

        @Suppress("DEPRECATION")
        val jvmMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutinesSwing)
                implementation(libs.ktor.client.cio)
                implementation(libs.java.jwt)
            }
        }
    }
}
