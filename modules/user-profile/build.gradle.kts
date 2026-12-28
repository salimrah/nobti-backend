plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":identity-access"))
    api(project(":provider-directory"))
    api(project(":queue-management"))
    api(project(":shared-kernel"))
}
