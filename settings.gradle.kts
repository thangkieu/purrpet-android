pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "PurrPet"
include(":app")

// The covers shared by the Purr apps, from the Purr Journal repository. See libs/purr-journal/covers/README.md.
include(":covers")
project(":covers").projectDir = file("libs/purr-journal/covers")
