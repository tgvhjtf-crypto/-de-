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

// The final Toolbox update ships only the migration screen. Keep the previous
// app sources for reference without packaging its game services or hooks.
project(":app").buildFileName = "migration.gradle.kts"
