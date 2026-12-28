// Which modules exist. This replaces the <modules> list of the Maven parent.
pluginManagement {
    includeBuild("build-logic") // our own plugin "nobti.java-module"
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    // Repositories are only declared here, not in the modules.
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "nobti-backend"

// Every folder in modules/ with a build.gradle.kts is a module, named ":<folder>".
file("modules").listFiles().orEmpty()
    .filter { it.resolve("build.gradle.kts").isFile }
    .sorted()
    .forEach {
        include(it.name)
        project(":${it.name}").projectDir = it
    }
