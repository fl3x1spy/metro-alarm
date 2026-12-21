import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    val xcf = XCFramework("MetroShared")
    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { target ->
        target.binaries.framework {
            baseName = "MetroShared"
            isStatic = true
            xcf.add(this)
        }
    }

    val generateSpbPackTestFixture = tasks.register("generateSpbPackTestFixture") {
        val packFile = rootProject.layout.projectDirectory.file("app/src/main/assets/packs/spb_metro_pack.json")
        val outDir = layout.buildDirectory.dir("generated/spbPackTestFixture/kotlin")
        inputs.file(packFile)
        outputs.dir(outDir)
        doLast {
            val raw = packFile.asFile.readText(Charsets.UTF_8)
            val escaped = raw
                .replace("$", "\${'$'}")
                .replace("\"\"\"", "\${\"\\\"\\\"\\\"\"}")
            val target = outDir.get().file("com/metroalarm/domain/routing/SpbPackTestFixture.kt").asFile
            target.parentFile.mkdirs()
            target.writeText(
                buildString {
                    appendLine("package com.metroalarm.domain.routing")
                    appendLine()
                    appendLine("internal const val SPB_PACK_JSON: String = \"\"\"")
                    append(escaped)
                    appendLine()
                    appendLine("\"\"\"")
                },
                Charsets.UTF_8
            )
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest {
            kotlin.srcDir(generateSpbPackTestFixture.map { it.outputs.files.singleFile })
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

android {
    namespace = "com.metroalarm.shared"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
