plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":notification-delivery"))
    api(project(":shared-kernel"))
}
