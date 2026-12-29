plugins {
    id("printbook.kotlin.jvm")
}

dependencies {
    api(projects.protocol.ipp)

    testImplementation(projects.testing.fakePrinter)
}
