plugins {
    id("nobti.java-module")
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(project(":account-statement"))
    implementation(project(":activity-log"))
    implementation(project(":admin-operations"))
    implementation(project(":ai-assist"))
    implementation(project(":appointment-booking"))
    implementation(project(":employee-management"))
    implementation(project(":identity-access"))
    implementation(project(":loyalty-program"))
    implementation(project(":media-storage"))
    implementation(project(":notification-delivery"))
    implementation(project(":package-giftcard"))
    implementation(project(":payment-processing"))
    implementation(project(":provider-announcement"))
    implementation(project(":provider-badge"))
    implementation(project(":provider-directory"))
    implementation(project(":provider-network"))
    implementation(project(":provider-promotion"))
    implementation(project(":provider-qa"))
    implementation(project(":provider-subscription"))
    implementation(project(":queue-management"))
    implementation(project(":referral-program"))
    implementation(project(":service-reminder"))
    implementation(project(":shared-config"))
    implementation(project(":shared-kernel"))
    implementation(project(":user-profile"))

    implementation(libs.firebase.admin)
    implementation(libs.flyway.postgresql)
    implementation(libs.logstash.logback.encoder)
    implementation(libs.nimbus.jose.jwt)
    implementation(libs.spring.websocket)
    developmentOnly(libs.spring.devtools)
}

tasks.jar {
    enabled = false // only the runnable jar is needed
}

// ./gradlew bootJar: the runnable jar, build/libs/nobti-backend.jar
tasks.bootJar {
    archiveFileName = "nobti-backend.jar"
}

// ./gradlew bootRun: starts in the root folder, where .env is
tasks.bootRun {
    workingDir = rootDir
}

// ./gradlew dockerTest: the tests that start their own database in Docker
tasks.register<Test>("dockerTest") {
    group = "verification"
    description = "Runs the tests that need Docker."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("docker")
    }
    // Docker REST API version used by Testcontainers. Its default (1.32) is refused by current Docker.
    systemProperty("api.version", providers.gradleProperty("docker.api.version").getOrElse("1.44"))
    outputs.upToDateWhen { false } // the result also depends on Docker
}

// ./gradlew flywayMigrate: see scripts/migrate.sh, which checks the variables. The type is in build-logic.
tasks.register<FlywayMigrate>("flywayMigrate") {
    group = "database"
    description = "Updates the database in SPRING_DATASOURCE_URL."
    migrations = layout.projectDirectory.dir("src/main/resources/db/migration")
    url = providers.environmentVariable("SPRING_DATASOURCE_URL")
    user = providers.environmentVariable("SPRING_DATASOURCE_USERNAME")
    password = providers.environmentVariable("SPRING_DATASOURCE_PASSWORD")
}
