// A small build of its own. Its result is the plugin "nobti.java-module", used by every module.
plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.spring.boot.plugin)
    implementation(libs.spring.dependency.management.plugin)
    implementation(libs.spotbugs.plugin)

    // For the task type FlywayMigrate, in the versions of Spring Boot.
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.flyway.postgresql)
    runtimeOnly(libs.postgresql)
}
