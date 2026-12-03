import de.greluc.krt.profit.basetool.conventions.BasetoolExtension
import de.greluc.krt.profit.basetool.conventions.catalog
import de.greluc.krt.profit.basetool.conventions.lombokNotation
import de.greluc.krt.profit.basetool.conventions.moduleBuildSettings
import de.greluc.krt.profit.basetool.conventions.requiredLibrary
import java.util.zip.ZipFile

plugins { java }

val basetool = extensions.create<BasetoolExtension>("basetool")
val catalog = project.catalog()

java { toolchain { languageVersion = JavaLanguageVersion.of(27) } }

// A set release gives the classpaths their target JVM without locating the toolchain (REQ-OPS-065).
basetool.javaRelease.convention(java.toolchain.languageVersion.map { it.asInt() })

listOf("compileOnly", "annotationProcessor", "testCompileOnly", "testAnnotationProcessor").forEach {
  dependencies.addProvider(it, lombokNotation())
}

listOf("compileOnly", "testCompileOnly").forEach {
  dependencies.add(it, catalog.requiredLibrary("jetbrains-annotations"))
}

val guavaFloor = dependencies.constraints.create(catalog.requiredLibrary("guava").get())

configurations.configureEach { if (isCanBeDeclared) dependencyConstraints.add(guavaFloor) }

val mockitoAgent =
  configurations.register("mockitoAgent") {
    isCanBeConsumed = false
    isTransitive = false
    description = "The mockito-core jar, attached to every Test JVM as a Java agent."
  }

tasks.withType<Test>().configureEach {
  val agent: FileCollection = mockitoAgent.get()
  jvmArgumentProviders.add(
    CommandLineArgumentProvider {
      agent.files.singleOrNull()?.let { listOf("-Xshare:off", "-javaagent:${it.absolutePath}") }
        ?: emptyList()
    },
  )
}

tasks
  .withType<Jar>()
  .matching { it.name == "jar" || it.name == "bootJar" }
  .configureEach {
    val archive = archiveFile
    val forbidden =
      setOf("application-test.yml", "application-test.yaml", "application-test.properties")
    doLast {
      val leaked =
        ZipFile(archive.get().asFile).use { zip ->
          zip
            .entries()
            .asSequence()
            .map { it.name }
            .filter { it.substringAfterLast('/') in forbidden }
            .toList()
        }
      check(leaked.isEmpty()) {
        "${archive.get().asFile.name} contains the test profile ($leaked). Test-only " +
          "configuration belongs in src/test/resources, never in a shipped jar (SEC-17)."
      }
    }
  }

val testMaxHeap = moduleBuildSettings().testMaxHeap

tasks.withType<Test>().configureEach {
  useJUnitPlatform()
  jvmArgs("--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow")
  maxHeapSize = testMaxHeap
  systemProperty("spring.profiles.active", "test")
}

tasks.withType<JavaCompile>().configureEach {
  options.encoding = "UTF-8"
  options.compilerArgs.addAll(
    listOf("-parameters", "-Xlint:unchecked", "-Xlint:deprecation", "-Xmaxwarns", "10000"),
  )
  options.release.convention(basetool.javaRelease)
}
