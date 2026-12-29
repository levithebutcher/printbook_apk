plugins {
    id("printbook.kotlin.jvm")
}

dependencies {
    api(projects.core.engine)

    testImplementation(projects.testing.support)
}
