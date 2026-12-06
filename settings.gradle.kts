pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "ArchNote"

include(":app")
include(":core:common")
include(":core:model")
include(":core:sketch")
include(":core:designsystem")
include(":core:ink")
include(":core:domain")
include(":core:database")
include(":core:data")
include(":core:math")
include(":feature:canvas")
include(":feature:library")
include(":feature:settings")
include(":tools:brushgen")
