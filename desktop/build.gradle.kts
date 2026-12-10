import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
    jvm()

    sourceSets {
        jvmMain.dependencies {
            implementation(project(":ui"))
            implementation(project(":shared"))
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.okhttp)
            implementation(libs.coil.svg)
            implementation("me.friwi:jcefmaven:152.0.6")
            if (System.getProperty("os.name").startsWith("Windows")) {
                val cpu = if (System.getProperty("os.arch") == "aarch64") "arm64" else "amd64"
                runtimeOnly("me.friwi:jcef-natives-windows-$cpu:jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83")
            }
            implementation(libs.okhttp)
            implementation(libs.okhttp.dnsoverhttps)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:${libs.versions.coroutines.get()}")
            implementation("net.java.dev.jna:jna-platform:5.18.1")
        }

        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

abstract class GenerateDesktopVersion : DefaultTask() {
    @get:Input
    abstract val versionName: Property<String>

    @get:OutputDirectory
    abstract val targetDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        targetDirectory.get().asFile.resolve("DesktopBuild.kt").apply {
            parentFile.mkdirs()
            writeText("package io.github.nodyssey.desktop\ninternal object DesktopBuild { const val version = \"${versionName.get()}\" }\n")
        }
    }
}

val generateDesktopVersion = tasks.register<GenerateDesktopVersion>("generateDesktopVersion") {
    versionName.set(providers.gradleProperty("nodyssey.versionName"))
    targetDirectory.set(layout.buildDirectory.dir("generated/desktop-version"))
}
kotlin.sourceSets.named("jvmMain") {
    kotlin.srcDir(generateDesktopVersion)
}

compose.desktop {
    application {
        mainClass = "io.github.nodyssey.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Nodyssey PC"
            packageVersion = providers.gradleProperty("nodyssey.versionName").get()
            licenseFile.set(rootProject.file("LICENSE"))
            includeAllModules = true
            windows {
                iconFile.set(project.file("src/jvmMain/resources/nodyssey.ico"))
                menu = true
                shortcut = true
                perUserInstall = true
                upgradeUuid = "ab8f4a28-f40c-4948-93d7-9789948a816d"
            }
        }
    }
}
