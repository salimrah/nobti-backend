// What all modules have in common. This replaces the Maven parent.
import com.github.spotbugs.snom.Confidence
import com.github.spotbugs.snom.Effort
import com.github.spotbugs.snom.SpotBugsTask
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    `java-library`
    jacoco
    id("io.spring.dependency-management")
    id("com.github.spotbugs")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
fun version(name: String) = libs.findVersion(name).get().requiredVersion
fun library(name: String) = libs.findLibrary(name).get()

group = "ma.nobti"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(version("java"))
    }
}

// Like <dependencyManagement> in Maven: these versions win, also for libraries of libraries.
dependencyManagement {
    imports {
        mavenBom(SpringBootPlugin.BOM_COORDINATES)
        mavenBom("io.grpc:grpc-bom:${version("grpc")}")
    }
    dependencies {
        dependency("com.nimbusds:nimbus-jose-jwt:${version("nimbus-jose-jwt")}")
        dependency("com.google.guava:guava:${version("guava")}")
        dependency("commons-io:commons-io:${version("commons-io")}")
    }
}

dependencies {
    implementation(libs.findBundle("common").get())
    runtimeOnly(library("postgresql"))

    compileOnly(library("lombok"))
    annotationProcessor(library("lombok"))

    testImplementation(libs.findBundle("testing").get())
    testCompileOnly(library("lombok"))
    testAnnotationProcessor(library("lombok"))
    testRuntimeOnly(library("junit-platform-launcher"))
}

configurations.configureEach {
    // Spring brings its own replacement (spring-jcl).
    exclude(group = "commons-logging", module = "commons-logging")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters") // Spring reads parameter names
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    useJUnitPlatform {
        excludeTags("docker") // these need Docker: ./gradlew dockerTest
    }
}

jacoco {
    toolVersion = version("jacoco")
}

spotbugs {
    toolVersion = version("spotbugs")
    effort = Effort.MAX
    reportLevel = Confidence.MEDIUM
    excludeFilter = rootProject.file("config/spotbugs/exclude.xml")
    ignoreFailures = true // findings are shown, but do not stop the build
}

tasks.withType<SpotBugsTask>().configureEach {
    enabled = name == "spotbugsMain" // not for tests
    reports.create("text")
    reports.create("html")
}
