plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":payment-processing"))
    api(project(":shared-config"))
    api(project(":shared-kernel"))

    implementation(libs.spring.websocket)
}
