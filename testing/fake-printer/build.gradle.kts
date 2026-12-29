plugins {
    id("printbook.kotlin.jvm")
    application
}


kotlin {
    // Test tooling, not a published API.
    explicitApi = org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode.Disabled
}

application {
    mainClass.set("io.github.levithebutcher.printbook.testing.fakeprinter.FakePrinterMainKt")
}

dependencies {
    api(projects.protocol.ipp)
    api(projects.protocol.pjl)
    api(projects.core.engine)
}
