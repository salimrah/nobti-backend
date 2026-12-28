plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":shared-kernel"))

    implementation(libs.caffeine)
    implementation(libs.caffeine.jcache)
    implementation(libs.firebase.admin)
    implementation(libs.hibernate.jcache)
    implementation(libs.sentry)
    implementation(libs.springdoc)
    implementation(libs.stripe.java)
    implementation(libs.twilio)
}
