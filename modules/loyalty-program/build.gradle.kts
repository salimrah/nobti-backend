plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":payment-processing"))
    api(project(":queue-management"))
}
