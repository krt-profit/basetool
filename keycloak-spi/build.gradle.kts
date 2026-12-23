plugins {
  id("basetool.java-conventions")
  id("basetool.quality-conventions")
  id("basetool.supply-chain-conventions")
}

description = "keycloak-spi"

basetool { javaRelease = 21 }

dependencies {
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
