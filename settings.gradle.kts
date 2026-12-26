pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Hosted runners sometimes share Maven Central's large-download rate limit.
        if (System.getenv("GITHUB_ACTIONS") == "true") {
            maven {
                url = uri("https://maven-central.storage-download.googleapis.com/maven2")
                content { includeGroup("org.robolectric") }
            }
        }
        mavenCentral()
        maven {
            url = uri("https://jitpack.io")
            content { includeGroupByRegex("com\\.github\\.MuntashirAkon.*") }
        }
    }
}
rootProject.name = "StretchBox"
include(":app")
