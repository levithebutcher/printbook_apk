plugins {
    id("printbook.kotlin.jvm")
}


dependencies {
    testImplementation(projects.testing.fakePrinter)
}
