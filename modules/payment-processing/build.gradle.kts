plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":shared-config"))
    api(project(":shared-kernel"))

    implementation(libs.stripe.java)
}
