import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

compose.resources {
    publicResClass = true
}

kotlin {
    iosArm64()
    iosSimulatorArm64()

    jvm()

    js {
        browser {
            binaries.executable()
        }
    }

    wasmJs {
        browser()
    }

    @Suppress("DEPRECATION")
    androidLibrary {
        namespace = "com.composeship.core"
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    val versionName = libs.versions.versionName.get()

    val generateAppVersionFile = tasks.register(
        "generateAppVersionFile",
    ) {
        description =
            "Generates AppVersion.kt with the current app version name"
        inputs.property("versionName", versionName)
        val outputDir =
            layout.buildDirectory.dir(
                "generated/sources/appVersion/kotlin",
            )
        outputs.dir(outputDir)
        doLast {
            val file = outputDir.get()
                .dir("com/composeship/core/domain/platform/AppVersion.kt").asFile
            file.parentFile.mkdirs()
            file.writeText(
                """
                package com.composeship.core.domain.platform

                internal const val APP_VERSION = "$versionName"
            """.trimIndent()
            )
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateAppVersionFile.map { it.outputs.files.singleFile })
        }
        androidMain.dependencies {
            implementation(libs.androidx.appcompat)
        }
        commonMain.dependencies {
            api(libs.multiplatform.settings)
            api(libs.multiplatform.settings.no.arg)

            @Suppress("DEPRECATION")
            implementation(compose.runtime)

            @Suppress("DEPRECATION")
            implementation(compose.foundation)

            @Suppress("DEPRECATION")
            implementation(compose.material3)
            api(libs.compose.components.resources)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}