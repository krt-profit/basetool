import java.util.zip.ZipFile
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
  id("basetool.java-conventions")
  id("basetool.quality-conventions")
  id("basetool.supply-chain-conventions")
}

description = "keycloak-spi"

basetool { javaRelease = 21 }

dependencies {
  constraints {
    compileOnly(libs.parsson)
    testImplementation(libs.parsson)
  }

  compileOnly(libs.keycloak.server.spi)
  compileOnly(libs.keycloak.server.spi.private)
  compileOnly(libs.keycloak.services)
  compileOnly(libs.keycloak.core)
  compileOnly(platform(libs.protobuf.bom))
  compileOnly(platform(libs.opentelemetry.bom))

  testImplementation(platform(libs.junit.bom))
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.mockito.core)
  testImplementation(libs.archunit.core) { exclude(group = "org.slf4j") }
  testImplementation(libs.mockito.junit.jupiter)
  "mockitoAgent"(libs.mockito.core)
  testImplementation(libs.keycloak.server.spi)
  testImplementation(libs.keycloak.server.spi.private)
  testImplementation(libs.keycloak.services)
  testImplementation(libs.keycloak.core)
  testImplementation(libs.jboss.logmanager) { isTransitive = false }
  testImplementation(platform(libs.protobuf.bom))
  testImplementation(platform(libs.opentelemetry.bom))
  testRuntimeOnly(libs.resteasy.core)
  testRuntimeOnly(libs.freemarker)
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val checkParssonIsolation =
  tasks.register("checkParssonIsolation") {
    group = "verification"
    description = "Checks that the Keycloak provider does not ship Parsson."
    val archive = tasks.jar.flatMap { it.archiveFile }
    val parsson = libs.parsson.get().module
    val hasParsson =
      configurations.runtimeClasspath.get().incoming.artifacts.resolvedArtifacts.map { artifacts ->
        artifacts.any {
          (it.id.componentIdentifier as? ModuleComponentIdentifier)?.moduleIdentifier == parsson
        }
      }
    inputs.property("runtimeHasParsson", hasParsson)
    inputs.file(archive).withPropertyName("providerJar").withPathSensitivity(PathSensitivity.NONE)
    doLast {
      check(!hasParsson.get()) { "Parsson is on the provider runtime classpath." }
      val nestedJar = Regex("parsson(-[0-9].*)?\\.jar")
      ZipFile(archive.get().asFile).use { zip ->
        check(
          zip.entries().asSequence().none {
            it.name.contains("org/eclipse/parsson/") ||
              nestedJar.matches(it.name.substringAfterLast('/'))
          },
        ) {
          "The provider JAR contains Parsson."
        }
      }
    }
  }

tasks.check { dependsOn(checkParssonIsolation) }

tasks.test {
  inputs
    .file(layout.settingsDirectory.file("docker-compose.yml"))
    .withPropertyName("composeFile")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .dir(layout.settingsDirectory.dir("docker/test-tls"))
    .withPropertyName("testTlsMaterial")
    .withPathSensitivity(PathSensitivity.RELATIVE)
}
