// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "de.minils.v8y"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.minils.v8y"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.7.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sideloadable test builds: sign with the local debug key until a release key exists.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            // A fresh JVM per test class: Media3 and Robolectric keep process-wide state.
            test.forkEvery = 1
            // Let Gradle fetch Robolectric's Android runtime instead of Robolectric's own downloader.
            test.doFirst {
                val jar = robolectricRuntime.singleFile
                test.systemProperty("robolectric.offline", "true")
                test.systemProperty("robolectric.dependency.dir", jar.parentFile.absolutePath)
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

val robolectricRuntime: Configuration by configurations.creating

/** Copies the licence files of the repository into the APK, so the app can show them. */
abstract class LicenseAssetsTask : DefaultTask() {
    @get:InputFile
    abstract val license: RegularFileProperty

    @get:InputFile
    abstract val notice: RegularFileProperty

    @get:InputFile
    abstract val dataLicense: RegularFileProperty

    @get:InputFile
    abstract val ccBySa: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val dir = outputDir.get().asFile.resolve("licenses")
        dir.deleteRecursively()
        dir.mkdirs()
        license.get().asFile.copyTo(dir.resolve("LICENSE.txt"))
        notice.get().asFile.copyTo(dir.resolve("NOTICE.txt"))
        dataLicense.get().asFile.copyTo(dir.resolve("DATA_LICENSE.txt"))
        ccBySa.get().asFile.copyTo(dir.resolve("CC-BY-SA-4.0.txt"))
    }
}

val licenseAssets = tasks.register<LicenseAssetsTask>("licenseAssets") {
    license.set(rootProject.layout.projectDirectory.file("LICENSE"))
    notice.set(rootProject.layout.projectDirectory.file("NOTICE"))
    dataLicense.set(rootProject.layout.projectDirectory.file("data/LICENSE"))
    ccBySa.set(rootProject.layout.projectDirectory.file("data/CC-BY-SA-4.0.txt"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(licenseAssets, LicenseAssetsTask::outputDir)
    }
}

dependencies {
    robolectricRuntime(libs.robolectric.android.all)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.media3.session)
    debugImplementation(libs.androidx.compose.ui.tooling)

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
