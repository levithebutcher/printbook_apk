plugins {
    id("printbook.kotlin.jvm")
}

dependencies {
    api(projects.core.engine)
    api(projects.transport.usb)
    api(projects.route.ipp)
    api(projects.route.pjl)
    api(projects.protocol.escpr)
    api(projects.protocol.ieee1284)

    testImplementation(projects.testing.usb)
    testImplementation(projects.testing.support)
}
