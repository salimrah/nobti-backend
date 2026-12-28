plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":provider-directory"))
    api(project(":shared-kernel"))
}
