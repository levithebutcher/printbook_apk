plugins {
    id("printbook.kotlin.jvm")
}

dependencies {
    api(projects.core.engine)
    api(projects.protocol.escpr)

    testImplementation(projects.testing.support)
}
