plugins {
    id("nobti.java-module")
}

dependencies {
    api(project(":payment-processing")) // ProviderLookupPort
    api(project(":shared-kernel"))

    implementation(project(":shared-config")) // FeatureFlags
}
