pluginManagement {
    includeBuild("build-logic")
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
    // Only Google + Maven Central: keeps the build F-Droid friendly and the supply chain small.
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "printbook"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":core:model")
include(":core:layout")
include(":core:engine")
include(":backend:raster")
include(":backend:pdf")
include(":backend:escpr")
include(":transport:network")
include(":transport:usb")
include(":route:ipp")
include(":route:pjl")
include(":route:usb")
include(":platform:render")
include(":platform:discovery")
include(":platform:usb")
include(":protocol:ieee1284")
include(":protocol:pjl")
include(":protocol:ipp")
include(":protocol:raster")
include(":protocol:escpr")
include(":testing:fake-printer")
include(":testing:support")
include(":testing:usb")
