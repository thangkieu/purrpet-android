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
        // The Drive library shared by the Purr apps.
        maven {
            url = uri("https://raw.githubusercontent.com/thangkieu/purr-components/maven")
            content { includeGroup("uk.purrspective") }
        }
    }
}
rootProject.name = "PurrPet"
include(":app")

// The covers shared by the Purr apps, from the Purr components repository. See libs/purr-components/README.md.
include(":covers")
project(":covers").projectDir = file("libs/purr-components/covers")
