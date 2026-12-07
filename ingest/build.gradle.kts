plugins {
  id("basetool.spring-app-conventions")
  id("basetool.quality-conventions")
  id("basetool.mutation-conventions")
  id("basetool.supply-chain-conventions")
  id("basetool.javadoc-conventions")
}

description = "ingest"

configurations { compileOnly { extendsFrom(configurations.annotationProcessor.get()) } }

dependencies {
  implementation("org.springframework.boot:spring-boot-starter-web")
  implementation("org.springframework.boot:spring-boot-starter-security")
  implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
  implementation("org.springframework.boot:spring-boot-starter-validation")
  implementation("org.springframework.boot:spring-boot-starter-actuator")
  implementation("io.micrometer:micrometer-registry-prometheus")
  implementation("org.springframework.boot:spring-boot-starter-opentelemetry") {
    exclude(group = "io.micrometer", module = "micrometer-registry-otlp")
  }
  implementation("org.springframework.boot:spring-boot-starter-data-redis")
  implementation("org.apache.commons:commons-pool2")
  implementation(libs.resilience4j.spring.boot3)
  implementation(libs.bucket4j.core)
  implementation(libs.json.schema.validator) {
    exclude(group = "tools.jackson.dataformat", module = "jackson-dataformat-yaml")
  }
  implementation(libs.logstash.logback.encoder)
  implementation(project(":logging-support"))
  implementation(project(":technical-support"))
  implementation(project(":tls-support"))

  annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

  developmentOnly("org.springframework.boot:spring-boot-devtools")

  "mockitoAgent"("org.mockito:mockito-core")

  testImplementation("org.springframework.boot:spring-boot-starter-test")
  testImplementation("org.springframework.boot:spring-boot-test-autoconfigure")
  testImplementation("org.springframework.security:spring-security-test")
  testImplementation(libs.okhttp3.mockwebserver)
  testImplementation(libs.okhttp3.tls)
  testImplementation(libs.testcontainers.junit)
  testImplementation(libs.archunit.core)
  testImplementation(project(":test-support"))
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val exchangeBaseline = layout.buildDirectory.dir("exchange-baseline")

tasks.test {
  inputs
    .dir(layout.settingsDirectory.dir("docs/exchange"))
    .withPropertyName("exchangeContractFixtures")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .file(layout.settingsDirectory.file("backend/src/main/resources/application.yml"))
    .withPropertyName("backendApplicationConfig")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .dir(layout.settingsDirectory.dir("docker/test-tls"))
    .withPropertyName("testTlsMaterial")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .dir(layout.settingsDirectory.dir("docker/redis"))
    .withPropertyName("redisContainerConfig")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .files(exchangeBaseline)
    .withPropertyName("exchangeContractBaseline")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  val baseline = exchangeBaseline
  jvmArgumentProviders.add(
    CommandLineArgumentProvider {
      listOf("-Dexchange.baseline=" + baseline.get().asFile.absolutePath)
    },
  )
}
