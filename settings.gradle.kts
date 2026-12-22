pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    // Use Google's GCS-backed Maven Central mirror ahead of repo.maven.apache.org so shared
    // GitHub Actions runner egress IPs do not fail with HTTP 429 Too Many Requests.
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    mavenCentral()
    gradlePluginPortal()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google {
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    mavenCentral()
    // kotlin-desktop-toolkit (native Wayland window, docs/kdt-wayland-plan.md). Only its group comes from here.
    maven("https://packages.jetbrains.team/maven/p/ij/intellij-dependencies") {
      content { includeGroup("org.jetbrains.kotlin-desktop-toolkit") }
    }
  }
}

plugins {
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "Wayfinder"

include(":app")
