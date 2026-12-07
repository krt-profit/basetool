plugins {
  `java-library`
  id("basetool.java-conventions")
  id("basetool.quality-conventions")
  id("basetool.spring-library-conventions")
}

description = "tls-support"

dependencies {
  compileOnly("org.apache.tomcat.embed:tomcat-embed-core")
  compileOnly("org.springframework.boot:spring-boot-tomcat")
  compileOnly("org.springframework.boot:spring-boot-actuator-autoconfigure")
  compileOnly("org.springframework.boot:spring-boot-autoconfigure")
  compileOnly("org.springframework.boot:spring-boot-micrometer-tracing-opentelemetry")
  compileOnly("io.opentelemetry:opentelemetry-exporter-otlp")
  compileOnly("org.slf4j:slf4j-api")

  testImplementation(project(":test-support"))
  testImplementation(libs.junit.jupiter)
  testImplementation("org.assertj:assertj-core")
  testImplementation("org.mockito:mockito-core")
  testImplementation("org.apache.tomcat.embed:tomcat-embed-core")
  testImplementation("org.springframework.boot:spring-boot-tomcat")
  testImplementation("org.springframework.boot:spring-boot-starter-web")
  testImplementation("org.springframework.boot:spring-boot-starter-actuator")
  testImplementation("org.springframework.boot:spring-boot-starter-opentelemetry") {
    exclude(group = "io.micrometer", module = "micrometer-registry-otlp")
  }
  testImplementation("org.springframework.boot:spring-boot-test")
  testImplementation("org.slf4j:slf4j-api")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.named<Test>("test") {
  inputs
    .dir(layout.settingsDirectory.dir("docker/test-tls"))
    .withPropertyName("testTlsMaterial")
    .withPathSensitivity(PathSensitivity.RELATIVE)
}
