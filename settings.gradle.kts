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

rootProject.name = "Phone"
include(":app")

// SpamWall's client library (and the rules engine it brings) is built from a SpamWall checkout
// next to this one. CI clones it there; override the folder with -PspamwallDir=... if needed.
includeBuild(providers.gradleProperty("spamwallDir").getOrElse("../SpamWall"))
