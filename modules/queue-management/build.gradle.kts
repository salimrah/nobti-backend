plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":shared-kernel"))

    implementation(libs.spring.websocket)
}
