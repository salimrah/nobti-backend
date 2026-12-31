plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":shared-kernel"))

    implementation(project(":shared-config")) // FeatureFlags
}
