import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)

    jvm("desktop")

    sourceSets {
        val desktopMain by getting {
            dependencies {
                implementation(project(":shared-core"))
                implementation(project(":shared-ui"))
                implementation(compose.desktop.currentOs)
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.jaudiotagger)
                implementation(libs.jna)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.junit)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.asahi.shiori.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Dmg)
            packageName = "Shiori"
            packageVersion = "1.2.0"
            description = "Shiori Music Player (Desktop)"
            vendor = "Asahi"

            // Explicitly bundle java.xml for TTML DOM parsing inside jlink runtime images
            modules(
                "java.desktop",
                "java.logging",
                "java.xml",
                "jdk.unsupported"
            )

            windows {
                menuGroup = "Shiori"
                upgradeUuid = "8d36f1a0-5b4d-4d2e-9a4a-6e5f4b7c2103"
                iconFile.set(project.file("src/desktopMain/resources/icons/shiori_icon.ico"))
            }

            linux {
                packageName = "shiori-player"
                debMaintainer = "0nnn"
                iconFile.set(project.file("src/desktopMain/resources/icons/shiori_icon.png"))
            }
        }
    }
}
