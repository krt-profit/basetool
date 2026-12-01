import java.io.File

plugins { id("org.springframework.boot") }

val resolvedAppVersion: Provider<String> = run {
  val projectVersion = project.version.toString()
  val repositoryRoot = rootDir
  val gitIsReachable =
    repositoryRoot.resolve(".git").exists() &&
      (System.getenv("PATH") ?: "").split(File.pathSeparator).any { entry ->
        entry.isNotBlank() &&
          sequenceOf("git", "git.exe", "git.cmd").any { name -> File(entry, name).isFile }
      }
  val gitDescribe =
    if (gitIsReachable) {
      providers.exec {
        commandLine("git", "describe", "--tags", "--always", "--dirty")
        workingDir = repositoryRoot
        isIgnoreExitValue = true
      }
    } else {
      null
    }
  providers
    .gradleProperty("appVersion")
    .filter { it.isNotBlank() }
    .orElse(
      providers.provider {
        gitDescribe?.let { describe ->
          runCatching {
            describe.result
              .get()
              .exitValue
              .takeIf { it == 0 }
              ?.let {
                describe.standardOutput.asText.get().trim().takeIf { out -> out.isNotBlank() }
              }
          }
            .getOrNull()
        } ?: projectVersion
      },
    )
    .map { it.removePrefix("v") }
}

springBoot { buildInfo { properties { version.set(resolvedAppVersion) } } }

normalization { runtimeClasspath { ignore("META-INF/build-info.properties") } }
