plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":queue-management"))
    api(project(":shared-kernel"))
}
