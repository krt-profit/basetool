package de.greluc.krt.profit.basetool.conventions

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.io.File
import java.util.jar.JarFile
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Narrows a module's Licensee report to the libraries its deliverable packs, for the licence page
 * (REQ-UI-021, ADR-0423).
 *
 * The report keeps Licensee's JSON shape. The task fails when a packed library has no Licensee
 * entry, so the page cannot leave out a jar that ships.
 */
@DisableCachingByDefault(because = "Filtering one small report is cheaper than a cache lookup")
abstract class ShippedLicenseReport : DefaultTask() {
  /** Licensee's JSON report of the module's runtime classpath. */
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val licenseeReport: RegularFileProperty

  /** The module whose deliverable this report describes, for the build log. */
  @get:Input abstract val module: Property<String>

  /** The `group:artifact:version` of every external library the deliverable packs. */
  @get:Input abstract val packedLibraries: SetProperty<String>

  /** The narrowed report, named after the module because the licence page reads it that way. */
  @get:OutputFile abstract val report: RegularFileProperty

  /**
   * Takes the packed libraries from [configuration]: every external module it resolves, except a
   * jar whose `Spring-Boot-Jar-Type` manifest attribute is one of [unpackedJarTypes].
   *
   * @param configuration the classpath the deliverable is assembled from
   * @param unpackedJarTypes the jar types the packaging leaves out; empty for a plain library
   */
  fun packedFrom(configuration: Provider<Configuration>, unpackedJarTypes: Set<String>) {
    packedLibraries.set(
      configuration
        .flatMap { classpath ->
          classpath.incoming
            .artifactView { componentFilter { it is ModuleComponentIdentifier } }
            .artifacts
            .resolvedArtifacts
        }
        .map { artifacts ->
          artifacts
            .filter { jarType(it.file) !in unpackedJarTypes }
            .mapNotNull(::coordinate)
            .toSortedSet()
        },
    )
  }

  /**
   * Writes the Licensee entries of [packedLibraries] to [report].
   *
   * @throws GradleException when a packed library has no entry in [licenseeReport]
   */
  @TaskAction
  fun write() {
    val packed = packedLibraries.get()
    val entries =
      (JsonSlurper().parse(licenseeReport.get().asFile) as List<*>).filterIsInstance<Map<*, *>>()
    val kept = entries.filter { coordinateOf(it) in packed }
    val unlisted = packed - kept.map(::coordinateOf).toSet()
    if (unlisted.isNotEmpty()) {
      throw GradleException(
        "${module.get()} packs libraries Licensee did not report: ${unlisted.joinToString()}",
      )
    }
    report.get().asFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(kept)), Charsets.UTF_8)
    logger.lifecycle(
      "shippedLicenseReport: ${kept.size} of ${entries.size} Licensee entries ship in ${module.get()}",
    )
  }

  companion object {
    /**
     * The `Spring-Boot-Jar-Type` values whose jars Spring Boot leaves out of `BOOT-INF/lib`, as its
     * Gradle plugin's `JarTypeFileSpec` lists them.
     */
    val BOOT_UNPACKED_JAR_TYPES: Set<String> = setOf("dependencies-starter", "development-tool")
  }
}

/**
 * The `group:artifact:version` of a resolved external module's artifact.
 *
 * @param artifact a resolved artifact
 * @return the coordinate, or `null` when the artifact does not come from an external module
 */
private fun coordinate(artifact: ResolvedArtifactResult): String? =
  (artifact.id.componentIdentifier as? ModuleComponentIdentifier)?.let {
    "${it.group}:${it.module}:${it.version}"
  }

/**
 * The `group:artifact:version` of one Licensee report entry.
 *
 * @param entry an entry of Licensee's JSON array
 * @return the coordinate
 */
private fun coordinateOf(entry: Map<*, *>): String =
  "${entry["groupId"]}:${entry["artifactId"]}:${entry["version"]}"

/**
 * The `Spring-Boot-Jar-Type` a jar's manifest declares; a file that is no jar declares none, and
 * Spring Boot packs it like any other library.
 *
 * @param file a resolved artifact
 * @return the declared type, or `null` when the file is no jar or its manifest declares none
 */
private fun jarType(file: File): String? =
  if (file.extension != "jar") {
    null
  } else {
    JarFile(file).use { it.manifest?.mainAttributes?.getValue("Spring-Boot-Jar-Type") }
  }
