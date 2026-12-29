plugins {
    id("printbook.android.library")
}

android {
    namespace = "io.github.levithebutcher.printbook.platform.discovery"
}

dependencies {
    api(projects.transport.network)
    implementation(libs.kotlinx.coroutines.android)
}
