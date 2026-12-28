plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":appointment-booking"))
    api(project(":loyalty-program"))
    api(project(":notification-delivery"))
    api(project(":payment-processing"))
    api(project(":queue-management"))
    api(project(":shared-config"))
    api(project(":shared-kernel"))

    implementation(libs.springdoc)
}
