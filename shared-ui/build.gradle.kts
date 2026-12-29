import com.android.build.gradle.LibraryExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

val desktopOnly = providers.gradleProperty("shiori.desktopOnly")
    .map { it.toBoolean() }
    .getOrElse(false)

if (!desktopOnly) {
    apply(plugin = "com.android.library")
}

kotlin {
    jvmToolchain(17)

    if (!desktopOnly) {
        androidTarget {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }

    jvm("desktop")

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":shared-core"))
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.animation)
            }
        }

        if (!desktopOnly) {
            val androidMain by getting {
                dependencies {
                    implementation(project(":overscroll_core"))
                    implementation(libs.androidx.core.ktx)
                    implementation(libs.coil.compose)
                    implementation(libs.haze)
                    implementation(libs.haze.materials)
                }
            }
        }

        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.junit)
                implementation(compose.desktop.currentOs)
            }
        }
    }
}

if (!desktopOnly) {
    extensions.configure<LibraryExtension>("android") {
        namespace = "com.asahi.shiori.shared.ui"
        compileSdk = 36

        defaultConfig {
            minSdk = 27
        }

        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("stability_config.conf")
    )
}
