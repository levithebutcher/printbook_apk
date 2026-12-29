plugins {
    id("printbook.android.application")
    id("printbook.android.compose")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.levithebutcher.printbook"

    defaultConfig {
        applicationId = "io.github.levithebutcher.printbook"
        versionCode = 5
        versionName = "0.2.0"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // Reproducible builds / F-Droid: no dependency-info blob that only Google can read.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.engine)
    implementation(projects.backend.raster)
    implementation(projects.backend.pdf)
    implementation(projects.backend.escpr)
    implementation(projects.protocol.escpr)
    implementation(projects.route.ipp)
    implementation(projects.route.usb)
    implementation(projects.platform.usb)
    implementation(projects.transport.network)
    implementation(projects.platform.render)
    implementation(projects.platform.discovery)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.ucrop)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.transition)
    implementation(libs.onnxruntime.android)
}
