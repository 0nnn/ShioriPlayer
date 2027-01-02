import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.io.File
import java.util.concurrent.TimeUnit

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

            // Bundle XML, JNDI/DNS, charsets, and EC TLS modules inside stripped jlink runtime images
            modules(
                "java.desktop",
                "java.logging",
                "java.naming",
                "java.xml",
                "jdk.charsets",
                "jdk.crypto.ec",
                "jdk.naming.dns",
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

val packagedAppBaseDir = layout.buildDirectory.dir("compose/binaries/main/app")

tasks.register("verifyPackagedDistributable") {
    group = "verification"
    description = "Runs headless TLS/DNS/XML self-checks inside the packaged jlink distributable runtime."
    dependsOn("createDistributable")
    doLast {
        val baseDir = packagedAppBaseDir.get().asFile
        check(baseDir.isDirectory) { "Distributable output directory not found: $baseDir" }

        val resultFile = layout.buildDirectory.file("tmp/verify-packaged-runtime.txt").get().asFile
        resultFile.parentFile?.mkdirs()
        if (resultFile.exists()) resultFile.delete()

        val javaBin = baseDir.walkTopDown().firstOrNull { file ->
            val rel = file.relativeTo(baseDir).invariantSeparatorsPath
            val inRuntime = rel.startsWith("runtime/") || rel.contains("/runtime/")
            file.isFile &&
                (file.name == "java" || file.name == "java.exe") &&
                file.parentFile?.name == "bin" &&
                inRuntime
        }

        val nativeLauncher = baseDir.walkTopDown().firstOrNull { file ->
            if (!file.isFile) return@firstOrNull false
            val rel = file.relativeTo(baseDir).invariantSeparatorsPath
            val inRuntime = rel.startsWith("runtime/") || rel.contains("/runtime/")
            if (inRuntime) return@firstOrNull false
            val isWindowsExe = file.name.equals("Shiori.exe", ignoreCase = true)
            val isLinuxLauncher = (file.name == "shiori-player" || file.name == "Shiori") &&
                file.parentFile?.name == "bin" &&
                file.canExecute()
            isWindowsExe || isLinuxLauncher
        }

        val command = when {
            nativeLauncher != null -> listOf(
                nativeLauncher.absolutePath,
                "--verify-packaged-runtime",
                "--verify-result-file=${resultFile.absolutePath}"
            )
            javaBin != null -> {
                val appDir = baseDir.walkTopDown().firstOrNull { dir ->
                    dir.isDirectory &&
                        dir.name == "app" &&
                        dir.listFiles()?.any { it.isFile && it.extension == "jar" } == true
                } ?: error("Packaged app JAR directory not found under $baseDir")
                listOf(
                    javaBin.absolutePath,
                    "-Djava.awt.headless=true",
                    "-cp",
                    appDir.absolutePath + File.separator + "*",
                    "com.asahi.shiori.desktop.MainKt",
                    "--verify-packaged-runtime",
                    "--verify-result-file=${resultFile.absolutePath}"
                )
            }
            else -> error("Neither native launcher nor runtime/bin/java found under $baseDir")
        }

        logger.lifecycle("Verifying packaged runtime via: ${command.first()}")
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val output = StringBuilder()
        val readerThread = Thread {
            runCatching {
                process.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                    output.appendLine(line)
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        val finished = process.waitFor(120, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            error("Packaged runtime verification timed out after 120s")
        }
        readerThread.join(2_000L)
        val exitCode = process.exitValue()
        val combinedOutput = output.toString().trim()
        val fileOutput = if (resultFile.isFile) resultFile.readText(Charsets.UTF_8).trim() else ""
        if (combinedOutput.isNotBlank()) logger.lifecycle(combinedOutput)
        if (fileOutput.isNotBlank() && fileOutput != combinedOutput) logger.lifecycle(fileOutput)

        check(exitCode == 0) {
            "Packaged runtime verification failed with exit code $exitCode:\n$combinedOutput\n$fileOutput"
        }
        check(
            fileOutput.contains("SHIORI_PACKAGED_RUNTIME_OK") ||
                combinedOutput.contains("SHIORI_PACKAGED_RUNTIME_OK")
        ) {
            "Packaged runtime verification did not emit SHIORI_PACKAGED_RUNTIME_OK:\n$combinedOutput\n$fileOutput"
        }
    }
}
