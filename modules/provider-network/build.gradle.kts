plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":payment-processing"))
    api(project(":shared-kernel"))
}
