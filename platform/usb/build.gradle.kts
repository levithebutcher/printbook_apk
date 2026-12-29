plugins {
    id("printbook.android.library")
}

android {
    namespace = "io.github.levithebutcher.printbook.platform.usb"
}

dependencies {
    api(projects.transport.usb)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
