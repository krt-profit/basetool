plugins {
  `java-library`
  id("basetool.java-conventions")
  id("basetool.checkstyle-conventions")
  id("basetool.spotless-conventions")
  id("basetool.spring-library-conventions")
}

description = "test-support"

dependencies {
  api("org.springframework:spring-web")
  api("org.springframework:spring-webmvc")
  api("org.springframework:spring-test")
  api("ch.qos.logback:logback-classic")
  api(libs.archunit.core) { exclude(group = "org.slf4j") }
  compileOnly("org.junit.platform:junit-platform-launcher")
  compileOnly("org.awaitility:awaitility")
  compileOnly("io.lettuce:lettuce-core")
  compileOnly(libs.testcontainers.junit)
  compileOnly(project(":tls-support"))
  compileOnly("org.springframework.boot:spring-boot-tomcat")
  compileOnly("org.apache.tomcat.embed:tomcat-embed-core")
  compileOnly("org.springframework.boot:spring-boot-test")
  compileOnly("org.springframework.boot:spring-boot-autoconfigure")
  compileOnly("org.springframework.boot:spring-boot-opentelemetry")
  compileOnly("org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry")
  compileOnly("io.opentelemetry:opentelemetry-exporter-otlp")
  compileOnly("io.opentelemetry:opentelemetry-sdk-trace")

  testImplementation("jakarta.servlet:jakarta.servlet-api")
  testImplementation(libs.junit.jupiter)
  testImplementation("org.assertj:assertj-core")
  testImplementation("org.awaitility:awaitility")
  testImplementation("org.mockito:mockito-core")
  testImplementation("org.junit.platform:junit-platform-launcher")
}

tasks.named<Test>("test") {
  inputs
    .files(
      layout.settingsDirectory.file("docker-compose.yml"),
      layout.settingsDirectory.file("quadlet/systemd/redis-session.container"),
      layout.settingsDirectory.file("quadlet/systemd/redis-shared.container"),
      layout.settingsDirectory.file("quadlet/systemd/db-backend.container"),
      layout.settingsDirectory.file("backend/src/test/resources/application-test.yml"),
    )
    .withPropertyName("productionImageSources")
    .withPathSensitivity(PathSensitivity.RELATIVE)
}
