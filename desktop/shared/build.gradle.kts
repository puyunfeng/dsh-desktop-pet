import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    id("com.rickclephas.kmp.nativecoroutines")
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    macosArm64 {
        binaries.framework {
            baseName = "DesktopPetShared"
            isStatic = false
        }
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlin.experimental.ExperimentalObjCName")
            languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi")
        }

        commonMain.dependencies {
            api("com.rickclephas.kmp:kmp-observableviewmodel-core:1.1.0")
            implementation("com.rickclephas.kmp:kmp-nativecoroutines-annotations:1.0.7")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
            implementation("io.ktor:ktor-client-core:3.6.2")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
        }
        jvmMain.dependencies {
            implementation("io.ktor:ktor-client-cio:3.6.2")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.1")
        }
        macosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:3.6.2")
        }
    }
}
