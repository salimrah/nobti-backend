plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":shared-config"))
    api(project(":shared-kernel"))

    implementation(libs.caffeine)
    implementation(libs.commons.lang3)
    implementation(libs.libphonenumber)
    implementation(libs.nimbus.jose.jwt)
    implementation(libs.spring.mail)
    implementation(libs.spring.webflux)
    implementation(libs.twilio)
}
