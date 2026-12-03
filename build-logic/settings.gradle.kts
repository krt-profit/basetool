pluginManagement {
  repositories {
    // Google's Central mirror first; plugin markers from the portal, except the licensee marker,
    // which only Central has (ADR-0401, ADR-0436).
    maven("https://maven-central.storage-download.googleapis.com/maven2/") {
      name = "Maven Central mirror (Google)"
      content {
        excludeModuleByRegex(
          ".*",
          "(?!app\\.cash\\.licensee\\.gradle\\.plugin$).*\\.gradle\\.plugin",
        )
      }
    }
    gradlePluginPortal()
    mavenCentral()
  }
}

dependencyResolutionManagement {
  repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
  repositories {
    maven("https://maven-central.storage-download.googleapis.com/maven2/") {
      name = "Maven Central mirror (Google)"
      content {
        excludeModuleByRegex(
          ".*",
          "(?!app\\.cash\\.licensee\\.gradle\\.plugin$).*\\.gradle\\.plugin",
        )
      }
    }
    gradlePluginPortal()
    mavenCentral()
  }
  versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}

rootProject.name = "build-logic"
