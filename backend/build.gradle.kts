plugins {
  id("idea")
  id("basetool.spring-app-conventions")
  id("basetool.app-version-conventions")
  id("basetool.quality-conventions")
  id("basetool.test-parts-conventions")
  id("basetool.mutation-conventions")
  id("basetool.supply-chain-conventions")
  id("basetool.javadoc-conventions")
  id("basetool.errorprone-conventions")
}

description = "backend"

configurations { compileOnly { extendsFrom(configurations.annotationProcessor.get()) } }

dependencies {
  implementation("org.springframework.boot:spring-boot-starter-web")
  implementation("org.springframework.boot:spring-boot-http-client")
  implementation("tools.jackson.dataformat:jackson-dataformat-cbor")
  implementation("org.springframework.boot:spring-boot-starter-data-jpa") {
    exclude(group = "org.springframework", module = "spring-aspects")
    exclude(group = "org.aspectj", module = "aspectjweaver")
  }
  implementation("org.springframework.boot:spring-boot-starter-security")
  implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
  implementation("org.springframework.boot:spring-boot-starter-validation")
  implementation("org.springframework.boot:spring-boot-starter-cache")
  implementation("org.springframework.boot:spring-boot-starter-data-redis")
  implementation("org.springframework.boot:spring-boot-starter-mail")
  implementation("com.github.ben-manes.caffeine:caffeine")
  implementation(libs.springdoc.openapi.starter.webmvc.api)
  implementation("org.springframework.boot:spring-boot-starter-actuator")
  implementation("io.micrometer:micrometer-registry-prometheus")
  implementation("org.springframework.boot:spring-boot-starter-opentelemetry") {
    exclude(group = "io.micrometer", module = "micrometer-registry-otlp")
  }
  implementation(libs.bucket4j.core)
  implementation(libs.semver4j.core)
  implementation(libs.logstash.logback.encoder)
  implementation(project(":logging-support"))
  implementation(project(":technical-support"))
  implementation(project(":tls-support"))

  implementation(libs.mapstruct.core)
  annotationProcessor(libs.mapstruct.processor)

  implementation("org.postgresql:postgresql")
  implementation(libs.flyway.core)
  implementation(libs.flyway.postgresql)

  implementation(libs.ojalgo.core)
  implementation(libs.openpdf.core)
  implementation(libs.zstd.jni)
  implementation(libs.guava)
  compileOnly(libs.errorprone.annotations)
  compileOnly(libs.spring.modulith.api)
  annotationProcessor(libs.lombok.mapstruct.binding)

  developmentOnly("org.springframework.boot:spring-boot-devtools")

  "mockitoAgent"("org.mockito:mockito-core")

  testImplementation(project(":test-support"))
  testImplementation("org.springframework.boot:spring-boot-starter-test")
  testImplementation("org.springframework.boot:spring-boot-test-autoconfigure")
  testImplementation("org.springframework.security:spring-security-test")
  testImplementation("io.opentelemetry:opentelemetry-sdk-testing")
  testImplementation(libs.testcontainers.junit)
  testImplementation(libs.testcontainers.postgresql)
  testImplementation(libs.archunit.core)
  testImplementation(libs.spring.modulith.core)
  testImplementation(libs.spring.modulith.docs)
  testImplementation(libs.okhttp3.mockwebserver)
  testImplementation(libs.json.schema.validator) {
    exclude(group = "tools.jackson.dataformat", module = "jackson-dataformat-yaml")
  }
  testImplementation(libs.verapdf.validation.model)
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

idea {
  module {
    inheritOutputDirs = true
    isDownloadJavadoc = true
    isDownloadSources = true
  }
}

tasks.named<com.github.spotbugs.snom.SpotBugsTask>("spotbugsMain") {
  excludeFilter.set(layout.settingsDirectory.file("config/spotbugs/exclude.xml"))
}

basetool { nullAwayPackages.add("de.greluc.krt.profit.basetool.backend") }

val moduleDocumentationTag = "module-documentation"
val moduleDocumentationTask = "moduleDocumentation"
val suiteTasks = tasks.withType<Test>().named { it != moduleDocumentationTask }

suiteTasks.configureEach {
  useJUnitPlatform { excludeTags(moduleDocumentationTag) }
  maxParallelForks = 2

  inputs
    .files(
      layout.settingsDirectory.file(
        "ingest/src/main/java/de/greluc/krt/profit/basetool/ingest/relay/ExchangeRelay.java",
      ),
      layout.settingsDirectory.file(
        "ingest/src/main/java/de/greluc/krt/profit/basetool/ingest/observability/ObservationPrivacyFilter.java",
      ),
      layout.settingsDirectory.file(
        "frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/kernel/observability/ObservationPrivacyFilter.java",
      ),
      layout.settingsDirectory.file(
        "ingest/src/main/java/de/greluc/krt/profit/basetool/ingest/observability/ScrubbedClientRequestObservationConvention.java",
      ),
      layout.settingsDirectory.file(
        "ingest/src/main/java/de/greluc/krt/profit/basetool/ingest/relay/KeycloakTrustSupport.java",
      ),
      layout.settingsDirectory.file(
        "ingest/src/main/java/de/greluc/krt/profit/basetool/ingest/assembly/ManagementPortSecurityConfig.java",
      ),
      layout.settingsDirectory.file(
        "frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/kernel/security/ManagementPortSecurityConfig.java",
      ),
      layout.settingsDirectory.file("ingest/src/main/resources/application.yml"),
      layout.settingsDirectory.file("frontend/src/main/resources/application.yml"),
    )
    .withPropertyName("crossModuleParitySources")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .dir(layout.settingsDirectory.file("ingest/src/main/resources/exchange/v1/schemas"))
    .withPropertyName("exchangeContractSchemas")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .dir(layout.settingsDirectory.file("docs/exchange/examples"))
    .withPropertyName("exchangeContractFixtures")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(
      layout.settingsDirectory.file(
        "frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/kernel/livesync/LiveSyncTopicClass.java",
      ),
    )
    .withPropertyName("liveSyncTopicRegistrySource")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("quadlet/env.d/backend.env.tmpl"))
    .withPropertyName("backendQuadletEnvTemplate")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("scripts/officer-cut-report.sql"))
    .withPropertyName("officerCutReport")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("scripts/storage-place-id-precheck.sql"))
    .withPropertyName("storagePlaceIdPrecheck")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .dir(layout.settingsDirectory.dir("docker/postgres"))
    .withPropertyName("postgresContainerConfig")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .dir(layout.settingsDirectory.dir("docker/test-tls"))
    .withPropertyName("testTlsMaterial")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("docker-compose.yml"))
    .withPropertyName("composeFile")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("docker/app/Dockerfile"))
    .withPropertyName("applicationImage")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .files(
      fileTree(layout.settingsDirectory.dir("frontend/src/e2e/resources")) { include("*.sql") },
    )
    .withPropertyName("e2eSeedScripts")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .files(
      layout.settingsDirectory.file(".github/ISSUE_TEMPLATE/exchange-client-application.yml"),
      layout.settingsDirectory.file("docker/sandbox/keycloak/realm-basetool.json"),
      fileTree(layout.settingsDirectory.dir("keycloak-theme/krt-theme/login/messages")),
    )
    .withPropertyName("exchangeCapabilityPublication")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("docker/sandbox/seed.sql"))
    .withPropertyName("sandboxSeedScript")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("scripts/db-owner-migration.sql"))
    .withPropertyName("dbOwnerMigration")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("scripts/db-runtime-role.sql"))
    .withPropertyName("dbRuntimeRole")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .files(
      layout.settingsDirectory.file("quadlet/systemd/backend-migrate.container"),
      layout.settingsDirectory.file("quadlet/systemd/backend.container"),
    )
    .withPropertyName("backendMigrationUnits")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  val authzMatrixUpdate = providers.systemProperty("authz.matrix.update").orElse("false")
  inputs.property("authzMatrixUpdate", authzMatrixUpdate)
  jvmArgumentProviders.add(
    CommandLineArgumentProvider { listOf("-Dauthz.matrix.update=" + authzMatrixUpdate.get()) },
  )

  val dashboardCatalogueUpdate =
    providers.systemProperty("dashboard.catalogue.update").orElse("false")
  inputs.property("dashboardCatalogueUpdate", dashboardCatalogueUpdate)
  jvmArgumentProviders.add(
    CommandLineArgumentProvider {
      listOf("-Ddashboard.catalogue.update=" + dashboardCatalogueUpdate.get())
    },
  )
}

tasks.register<JavaExec>("measureRouteSearch") {
  group = "verification"
  description =
    "Reports the run times of the trade route search; -ProuteMarket=<folder> takes stored UEX answers, " +
      "-ProuteMargin=<percent> a safety margin."
  dependsOn(tasks.named("testClasses"))
  classpath = sourceSets["test"].runtimeClasspath
  mainClass.set(
    "de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteSearchMeasurement",
  )
  args(
    providers.gradleProperty("routeMarket").getOrElse(""),
    providers.gradleProperty("routeMargin").getOrElse("0"),
  )
  maxHeapSize = "1g"
}

tasks.register<JavaExec>("compareRouteForecasts") {
  group = "verification"
  description =
    "Compares trade route forecasts with later quotes from a local -ProuteObservations=<file>."
  dependsOn(tasks.named("testClasses"))
  classpath = sourceSets["test"].runtimeClasspath
  mainClass.set("de.greluc.krt.profit.basetool.backend.traderoute.internal.MarketComparison")
  args(
    providers.gradleProperty("routeObservations").getOrElse(""),
    providers.gradleProperty("routeEtaMinutes").getOrElse("60"),
    providers.gradleProperty("routeToleranceMinutes").getOrElse("15"),
    providers.gradleProperty("routeHoldScu").getOrElse("256"),
  )
}

tasks.register<Test>(moduleDocumentationTask) {
  group = "documentation"
  description =
    "Writes the Spring Modulith module canvases and diagrams to build/spring-modulith-docs."
  val test = sourceSets["test"]
  testClassesDirs = test.output.classesDirs
  classpath = test.runtimeClasspath
  useJUnitPlatform { includeTags(moduleDocumentationTag) }
  extensions.configure<JacocoTaskExtension> { isEnabled = false }
  outputs.dir(layout.buildDirectory.dir("spring-modulith-docs"))
}

tasks.register<JavaExec>("characterizeCacheBudgets") {
  group = "verification"
  description = "Measures synthetic cache value shapes and a fixed mixed-locality request trace."
  dependsOn(tasks.named("testClasses"))
  classpath = sourceSets["test"].runtimeClasspath
  mainClass.set("de.greluc.krt.profit.basetool.backend.platform.internal.CacheBudgetMeasurement")
  maxHeapSize = "512m"
  jvmArgs("-XX:+UseCompactObjectHeaders")
}
