import com.github.gradle.node.npm.task.NpmTask
import com.github.gradle.node.npm.task.NpxTask
import com.github.gradle.node.task.NodeTask
import de.greluc.krt.profit.basetool.conventions.GenerateWireRecords
import de.greluc.krt.profit.basetool.conventions.OssLicensePolicy
import de.greluc.krt.profit.basetool.conventions.ShippedLicenseReport
import de.greluc.krt.profit.basetool.conventions.backendModuleDirectories
import de.greluc.krt.profit.basetool.conventions.registerNodeScriptTest
import java.util.zip.ZipFile
import org.springframework.boot.gradle.tasks.bundling.BootJar

buildscript {
  dependencies {
    constraints {
      classpath(libs.handlebars)
      classpath(libs.commons.lang3)
      classpath(libs.jackson2.plugins.databind)
      classpath(libs.jackson3.databind)
      classpath(libs.guava)
    }
  }
}

plugins {
  id("basetool.spring-app-conventions")
  id("basetool.app-version-conventions")
  id("basetool.quality-conventions")
  id("basetool.mutation-conventions")
  id("basetool.supply-chain-conventions")
  id("com.github.node-gradle.node")
  alias(libs.plugins.openapi.generator)
}

description = "frontend"

val generatedContract = layout.buildDirectory.dir("generated/openapi")

val generateDefaultMessages =
  tasks.register<Sync>("generateDefaultMessages") {
    from(layout.projectDirectory.file("src/main/resources/messages_de.properties")) {
      rename { "messages.properties" }
    }
    into(layout.buildDirectory.dir("generated/default-messages"))
  }

sourceSets.named("main") { resources.srcDir(generateDefaultMessages) }

openApiGenerate {
  generatorName.set("java")
  inputSpec.set(
    layout.settingsDirectory.file("backend/src/main/resources/api/openapi.json"),
  )
  cleanupOutput.set(true)
  outputDir.set(generatedContract)
  modelPackage.set("de.greluc.krt.profit.basetool.frontend.contract.model")
  apiPackage.set("de.greluc.krt.profit.basetool.frontend.contract.api")
  packageName.set("de.greluc.krt.profit.basetool.frontend.contract")
  globalProperties.set(mapOf("models" to "", "modelDocs" to "false", "modelTests" to "false"))
  configOptions.set(
    mapOf(
      "library" to "native",
      "serializationLibrary" to "jackson",
      "useJackson3" to "true",
      "useJakartaEe" to "true",
      "openApiNullable" to "false",
      "hideGenerationTimestamp" to "true",
      "supportUrlQuery" to "false",
      "sourceFolder" to "src/main/java",
    ),
  )
}

tasks.openApiGenerate.configure {
  inputs
    .file(layout.settingsDirectory.file("backend/src/main/resources/api/openapi.json"))
    .withPropertyName("openapiSpecFile")
    .withPathSensitivity(PathSensitivity.RELATIVE)
}

sourceSets.named("test") { java.srcDir(generatedContract.map { it.dir("src/main/java") }) }

spotless { java { target("src/**/*.java") } }

tasks.named<JavaCompile>("compileTestJava") { dependsOn(tasks.openApiGenerate) }

tasks.named<Test>("test") { useJUnitPlatform { excludeTags("resource-profile") } }

tasks.register<Test>("resourceProfileTest") {
  group = "verification"
  description = "Profiles bounded frontend transfers and OAuth retention with synthetic local data."
  testClassesDirs = sourceSets["test"].output.classesDirs
  classpath = sourceSets["test"].runtimeClasspath
  useJUnitPlatform { includeTags("resource-profile") }
  maxHeapSize = "1024m"
  maxParallelForks = 1
  systemProperty(
    "basetool.resource-profile-output",
    providers.gradleProperty("resourceProfileOutput").get(),
  )
  outputs.upToDateWhen { false }
}

dependencies {
  implementation("org.springframework.boot:spring-boot-starter-web")
  implementation("org.springframework.boot:spring-boot-starter-webflux")
  implementation("tools.jackson.dataformat:jackson-dataformat-cbor")
  implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
  implementation("org.springframework.boot:spring-boot-starter-security")
  implementation("org.springframework.boot:spring-boot-starter-oauth2-client")
  implementation("org.springframework.boot:spring-boot-starter-websocket")
  implementation("org.thymeleaf.extras:thymeleaf-extras-springsecurity6")
  implementation("org.springframework.boot:spring-boot-starter-validation")
  implementation("org.springframework.boot:spring-boot-starter-cache")
  implementation("com.github.ben-manes.caffeine:caffeine")
  implementation(libs.commonmark.core)
  implementation("org.springframework.boot:spring-boot-starter-actuator")
  implementation("io.micrometer:micrometer-registry-prometheus")
  implementation("org.springframework.boot:spring-boot-starter-opentelemetry") {
    exclude(group = "io.micrometer", module = "micrometer-registry-otlp")
  }
  implementation("org.springframework.session:spring-session-data-redis")
  implementation("org.springframework.boot:spring-boot-starter-data-redis")
  implementation(libs.resilience4j.spring.boot3)
  implementation(libs.resilience4j.reactor)
  implementation(libs.micrometer.context.propagation)
  implementation(libs.logstash.logback.encoder)
  implementation(project(":logging-support"))
  implementation(project(":technical-support"))
  implementation(project(":tls-support"))

  annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

  "mockitoAgent"("org.mockito:mockito-core")

  testImplementation(project(":test-support"))
  testImplementation("org.springframework.boot:spring-boot-starter-test")
  testImplementation("org.springframework.boot:spring-boot-test-autoconfigure")
  testImplementation("org.springframework.security:spring-security-test")
  testImplementation("io.projectreactor:reactor-test")
  testImplementation(libs.okhttp3.mockwebserver)
  testImplementation(libs.okhttp3.tls)
  testImplementation(libs.archunit.core)
  testImplementation(libs.testcontainers.junit)
}

tasks.named<org.cyclonedx.gradle.CyclonedxDirectTask>("cyclonedxDirectBom") {
  skipConfigs.set(listOf("^e2e.*"))
}

val ossLicenseReports = configurations.dependencyScope("ossLicenseReports")
val ossLicenseReportFiles =
  configurations.resolvable("ossLicenseReportFiles") {
    extendsFrom(ossLicenseReports.get())
    attributes { attribute(Usage.USAGE_ATTRIBUTE, objects.named("oss-license-report")) }
  }

dependencies {
  "ossLicenseReports"(project(":backend"))
  "ossLicenseReports"(project(":ingest"))
  "ossLicenseReports"(project(":keycloak-spi"))
}

val generatedOssLicenses = layout.buildDirectory.dir("generated/oss-licenses")

val generateOssLicenses =
  tasks.register("generateOssLicenses") {
    group = "build"
    description = "Merges the shipped modules' licence reports into oss/oss-licenses.json."

    val moduleReports =
      files(
        ossLicenseReportFiles,
        tasks.named<ShippedLicenseReport>("shippedLicenseReport").flatMap { it.report },
      )
    val bundledComponents =
      files(
        file("oss-bundled-components.json"),
        layout.settingsDirectory.file("healthcheck/oss-components.json"),
      )
    val urlAliases = OssLicensePolicy.urlAliases
    val coordinateOverrides = OssLicensePolicy.overrideLicenses
    val generator = "licensee ${libs.versions.licensee.get()}"
    val outputFile = generatedOssLicenses.map { it.file("oss/oss-licenses.json") }

    inputs
      .files(moduleReports)
      .withPropertyName("moduleReports")
      .withPathSensitivity(PathSensitivity.NAME_ONLY)
    inputs
      .files(bundledComponents)
      .withPropertyName("bundledComponents")
      .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.property("urlAliases", urlAliases)
    inputs.property("coordinateOverrides", coordinateOverrides)
    inputs.property("generator", generator)
    outputs.dir(generatedOssLicenses)

    doLast {
      val slurper = groovy.json.JsonSlurper()

      val spdxList =
        app.cash.licensee.LicenseeTask::class
          .java
          .classLoader
          .getResource("app/cash/licensee/licenses.json")
          ?.let { slurper.parse(it) as Map<*, *> }
          ?: throw GradleException("Licensee's bundled SPDX list is missing; cannot name licences")
      val spdx =
        (spdxList["licenses"] as List<*>).filterIsInstance<Map<*, *>>().associate {
          val link = (it["seeAlso"] as? List<*>)?.firstOrNull() ?: it["reference"]
          it["licenseId"] as String to (it["name"] as String to link as String?)
        }
      fun spdxLicense(id: String): Map<String, String?> {
        val (name, link) =
          spdx[id] ?: throw GradleException("'$id' is not an SPDX identifier Licensee knows")
        return mapOf("spdxId" to id, "name" to name, "url" to link)
      }

      val components = sortedMapOf<String, MutableMap<String, Any?>>()
      moduleReports.files
        .sortedBy { it.name }
        .forEach { report ->
          val module = report.nameWithoutExtension
          (slurper.parse(report) as List<*>).filterIsInstance<Map<*, *>>().forEach { artifact ->
            val name = "${artifact["groupId"]}:${artifact["artifactId"]}"
            val version = artifact["version"] as String
            val entry =
              components.getOrPut("$name:$version") {
                val override = coordinateOverrides[name]
                val licenses =
                  if (override != null) {
                    listOf(spdxLicense(override))
                  } else {
                    val known =
                      (artifact["spdxLicenses"] as? List<*>)
                        .orEmpty()
                        .filterIsInstance<Map<*, *>>()
                        .map {
                          mapOf(
                            "spdxId" to it["identifier"],
                            "name" to it["name"],
                            "url" to it["url"],
                          )
                        }
                    val unknown =
                      (artifact["unknownLicenses"] as? List<*>)
                        .orEmpty()
                        .filterIsInstance<Map<*, *>>()
                        .map {
                          val alias = urlAliases[it["url"]]
                          if (alias != null) {
                            spdxLicense(alias)
                          } else {
                            mapOf("spdxId" to null, "name" to it["name"], "url" to it["url"])
                          }
                        }
                    (known + unknown).distinctBy { it["spdxId"] ?: it["name"] }
                  }
                mutableMapOf(
                  "name" to name,
                  "version" to version,
                  "title" to artifact["name"],
                  "url" to (artifact["scm"] as? Map<*, *>)?.get("url"),
                  "modules" to sortedSetOf<String>(),
                  "licenses" to licenses,
                )
              }
            @Suppress("UNCHECKED_CAST") (entry["modules"] as MutableSet<String>).add(module)
          }
        }

      val bundled =
        bundledComponents.files.flatMap { report ->
          ((slurper.parse(report) as Map<*, *>)["components"] as List<*>).filterIsInstance<
            Map<*, *>,
          >()
        }

      val out = outputFile.get().asFile
      out.parentFile.mkdirs()
      out.writeText(
        groovy.json.JsonOutput.prettyPrint(
          groovy.json.JsonOutput.toJson(
            mapOf(
              "generator" to generator,
              "components" to components.values + bundled,
            ),
          ),
        ),
        Charsets.UTF_8,
      )
      logger.lifecycle(
        "generateOssLicenses: ${components.size} libraries + ${bundled.size} bundled components",
      )
    }
  }

sourceSets.named("main") { resources.srcDir(generateOssLicenses) }

val backendDtoMirrorTrees = backendModuleDirectories().map { it.dir("src/main/java") }

val updateSnapshots = providers.gradleProperty("updateSnapshots").map { "true" }.orElse("false")

val frontendBootJar = tasks.named<BootJar>("bootJar").flatMap { it.archiveFile }

tasks.named<Test>("test") {
  systemProperty("basetool.updateSnapshots", updateSnapshots.get())

  val bootJar = frontendBootJar
  inputs.property(
    "frontendBootLibraries",
    bootJar.map { archive ->
      ZipFile(archive.asFile).use { zip ->
        zip
          .entries()
          .asSequence()
          .map { it.name }
          .filter { it.startsWith("BOOT-INF/lib/") && it.endsWith(".jar") }
          .sorted()
          .toList()
      }
    },
  )
  jvmArgumentProviders.add(
    CommandLineArgumentProvider {
      listOf("-Dbasetool.frontendBootJar=" + bootJar.get().asFile.absolutePath)
    },
  )

  inputs
    .files(backendDtoMirrorTrees.map { fileTree(it) { include("**/*.java") } })
    .withPropertyName("backendDtoMirrorSources")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("backend/src/main/resources/api/openapi.json"))
    .withPropertyName("backendOpenApiDocument")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("backend/src/main/resources/application-prod.yml"))
    .withPropertyName("backendProdConfig")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .files(
      fileTree(layout.settingsDirectory.dir("backend/src/main/resources/db/migration")) {
        include("*.sql")
      },
    )
    .withPropertyName("backendMigrations")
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
    .files(
      layout.settingsDirectory.file(
        "frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/E2eStackExtension.java",
      ),
      layout.settingsDirectory.file("frontend/src/e2e/resources/realm-export.e2e.json"),
      layout.settingsDirectory.file("docker/sandbox/keycloak/realm-basetool.json"),
    )
    .withPropertyName("e2eAudienceParitySources")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .file(layout.settingsDirectory.file("docker-compose.e2e.yml"))
    .withPropertyName("e2eCatalogueSchedulerIsolation")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .files(
      fileTree(layout.settingsDirectory.dir(".github")) {
        include("actions/**", "scripts/**", "workflows/**")
      },
      fileTree(layout.settingsDirectory) { include("docker-compose*.yml") },
    )
    .withPropertyName("e2eImageBuildDefinitions")
    .withPathSensitivity(PathSensitivity.RELATIVE)

  inputs
    .files(fileTree("src/e2e/java") { include("**/*.java") })
    .withPropertyName("e2eSourcesForTestProfileScan")
    .withPathSensitivity(PathSensitivity.RELATIVE)
  inputs
    .files(
      fileTree("src/main/resources/static/fonts"),
      fileTree(layout.settingsDirectory.dir("backend/src/main/resources/fonts")),
      fileTree(layout.settingsDirectory.dir("keycloak-theme")),
      fileTree(layout.settingsDirectory.dir("docker/maintenance")),
      layout.settingsDirectory.file("docker/app/Dockerfile"),
      layout.settingsDirectory.file("docker/keycloak-server/Dockerfile"),
      layout.settingsDirectory.file("healthcheck/oss-components.json"),
      file("oss-bundled-components.json"),
      file("package-lock.json"),
    )
    .withPropertyName("ossBundledComponentSources")
    .withPathSensitivity(PathSensitivity.RELATIVE)
}

val cssSourceDir = layout.projectDirectory.dir("src/main/resources/static/css")
val minifiedCssDir = layout.buildDirectory.dir("generated/minified-css")

val minifyStaticCss =
  tasks.register("minifyStaticCss") {
    group = "build"
    description = "Writes minified copies of the CSS sources for processResources to ship (L-2)."

    val sourceRoot = cssSourceDir.asFile
    val outputDir = minifiedCssDir
    inputs
      .files(fileTree(cssSourceDir) { include("**/*.css") })
      .withPropertyName("cssSources")
      .withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(outputDir)

    doLast {
      val outputRoot = outputDir.get().asFile
      outputRoot.deleteRecursively()
      val blockComment = Regex("""/\*[\s\S]*?\*/""")
      var totalBefore = 0L
      var totalAfter = 0L
      sourceRoot
        .walkTopDown()
        .filter { it.isFile && it.extension == "css" }
        .forEach { source ->
          val original = source.readText(Charsets.UTF_8)
          val withoutComments = blockComment.replace(original, "")
          val minified =
            withoutComments
              .lineSequence()
              .map { it.trim() }
              .filter { it.isNotEmpty() }
              .joinToString(separator = "\n")
              .plus("\n")
          val target = outputRoot.resolve(source.relativeTo(sourceRoot).path)
          target.parentFile.mkdirs()
          target.writeText(minified, Charsets.UTF_8)
          totalBefore += original.toByteArray(Charsets.UTF_8).size.toLong()
          totalAfter += minified.toByteArray(Charsets.UTF_8).size.toLong()
        }
      if (totalBefore > 0) {
        val pct = 100.0 * (totalBefore - totalAfter) / totalBefore
        logger.lifecycle(
          "minifyStaticCss: ${totalBefore} -> ${totalAfter} bytes (-${"%.1f".format(pct)}%)",
        )
      }
    }
  }

tasks.named<ProcessResources>("processResources") {
  val originalCss = cssSourceDir.asFile
  exclude { it.file.extension == "css" && it.file.startsWith(originalCss) }
  from(minifyStaticCss) { into("static/css") }
}

sourceSets { create("e2e") }

configurations["e2eImplementation"].extendsFrom(configurations["testImplementation"])

configurations["e2eRuntimeOnly"].extendsFrom(configurations["testRuntimeOnly"])

dependencies {
  "e2eImplementation"(libs.playwright)
  "e2eImplementation"(libs.axe.core.playwright)
  "e2eImplementation"("org.postgresql:postgresql")
  "e2eRuntimeOnly"("org.junit.platform:junit-platform-launcher")
  "e2eCompileOnly"("org.projectlombok:lombok")
  "e2eAnnotationProcessor"("org.projectlombok:lombok")
  "e2eCompileOnly"(libs.jetbrains.annotations)
}

val playwrightInstall =
  tasks.register<JavaExec>("playwrightInstall") {
    group = "verification"
    description =
      "Installs the Playwright browsers for e2eTest/smokeTest (all three, or -Pe2e.browser only)."
    classpath = sourceSets["e2e"].runtimeClasspath
    mainClass.set("com.microsoft.playwright.CLI")
    val withDeps =
      System.getenv("CI") == "true" &&
        System.getProperty("os.name").orEmpty().lowercase().contains("linux")
    val allBrowsers = listOf("chromium", "firefox", "webkit")
    val requested = (findProperty("e2e.browser") as String?)?.trim()?.lowercase()
    val browsers =
      when {
        requested.isNullOrEmpty() -> allBrowsers
        requested in allBrowsers -> listOf(requested)
        else ->
          throw GradleException(
            "-Pe2e.browser=$requested is not one of $allBrowsers; nothing would be installed for it",
          )
      }
    setArgs(
      if (withDeps) listOf("install", "--with-deps") + browsers else listOf("install") + browsers,
    )
  }

val playwrightSuiteConfig: Test.() -> Unit = {
  group = "verification"
  testClassesDirs = sourceSets["e2e"].output.classesDirs
  classpath = sourceSets["e2e"].runtimeClasspath
  dependsOn(playwrightInstall)
  dependsOn("minifyStaticCss")
  outputs.upToDateWhen { false }
  outputs.cacheIf { false }
  environment("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")
  mapOf("E2E_USERNAME" to "e2e.username", "E2E_PASSWORD" to "e2e.password").forEach { (env, prop) ->
    System.getenv(env)?.takeIf { it.isNotBlank() }?.let { systemProperty(prop, it) }
  }
  listOf(
      "e2e.baseUrl",
      "e2e.browser",
      "e2e.layoutDevices",
      "e2e.username",
      "e2e.password",
      "e2e.hostResolverRules",
      "e2e.prebuilt",
    )
    .forEach { key -> (findProperty(key) as String?)?.let { systemProperty(key, it) } }
}

tasks.register<Test>("e2eTest") {
  description =
    "Runs the destructive Playwright e2e flows against an isolated stack (JUnit tag: e2e);" +
      " -Pe2e.shard=<index>/<total> runs one shard of them, -Pe2e.tag=<tag> only those that" +
      " also carry the tag."
  playwrightSuiteConfig()
  val extraTag = (findProperty("e2e.tag") as String?)?.takeIf { it.isNotBlank() }
  useJUnitPlatform { includeTags(listOfNotNull("e2e", extraTag).joinToString(" & ")) }
  (findProperty("e2e.shard") as String?)?.let { systemProperty("basetool.test.shard", it) }
}

tasks.register<Test>("smokeTest") {
  description =
    "Runs the non-destructive Playwright smoke checks (JUnit tag: smoke); set E2E_BASE_URL for staging."
  playwrightSuiteConfig()
  useJUnitPlatform { includeTags("smoke") }
}

val previewStackConfig: JavaExec.(String) -> Unit = { verb ->
  group = "verification"
  classpath = sourceSets["e2e"].runtimeClasspath
  mainClass.set("de.greluc.krt.profit.basetool.frontend.e2e.PreviewStack")
  args(verb)
  workingDir = layout.projectDirectory.asFile
  outputs.upToDateWhen { false }
}

tasks.register<JavaExec>("previewStackUp") {
  description =
    "Builds, starts and seeds this checkout's E2E stack and leaves it running for manual inspection."
  previewStackConfig("up")
  dependsOn("minifyStaticCss")
  (findProperty("e2e.prebuilt") as String?)?.let { systemProperty("e2e.prebuilt", it) }
}

tasks.register<JavaExec>("previewStackDown") {
  description = "Stops the stack previewStackUp started and removes its volumes."
  previewStackConfig("down")
}

tasks.register<Test>("assetProfileTest") {
  description = "Measures cold legal-page asset bytes and Chromium script execution."
  playwrightSuiteConfig()
  useJUnitPlatform { includeTags("asset-profile") }
  systemProperty(
    "basetool.resource-profile-output",
    providers.gradleProperty("resourceProfileOutput").get(),
  )
  systemProperty(
    "basetool.asset-profile-baseline-css",
    providers.gradleProperty("assetProfileBaselineCss").get(),
  )
}

node {
  version.set(libs.versions.node.get())
  download.set(true)
  distBaseUrl.set(null as String?)
  npmInstallCommand.set("ci")
}

val lintCss =
  tasks.register<NpxTask>("lintCss") {
    group = "verification"
    description = "Lints CSS sources with Stylelint (strict; fails the build on findings)."
    dependsOn(tasks.named("npmInstall"))
    command.set("stylelint")
    args.set(listOf("src/main/resources/static/css/**/*.css"))
    ignoreExitValue.set(false)
    inputs.files(fileTree("src/main/resources/static/css") { include("**/*.css") })
    inputs.file("package.json")
    inputs.file(".stylelintrc.json")
  }

val lintCssInline =
  tasks.register<NpxTask>("lintCssInline") {
    group = "verification"
    description = "Lints any Thymeleaf <style> block with Stylelint's template rule set."
    dependsOn(tasks.named("npmInstall"))
    command.set("stylelint")
    args.set(
      listOf(
        "--config",
        ".stylelintrc.templates.json",
        "src/main/resources/templates/**/*.html",
      ),
    )
    ignoreExitValue.set(false)
    inputs.files(fileTree("src/main/resources/templates") { include("**/*.html") })
    inputs.file("package.json")
    inputs.file(".stylelintrc.templates.json")
  }

val probeSource =
  layout.projectDirectory.file(
    "src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/TouchClassLayoutE2eTest.java",
  )
val extractProbeScript = layout.projectDirectory.file("scripts/extract-probe-js.mjs")
val extractedProbe = layout.buildDirectory.file("probe/probe.js")

val extractProbeJs =
  tasks.register<NodeTask>("extractProbeJs") {
    group = "verification"
    description = "Extracts the e2e probe script out of its Java text block so eslint can read it."
    dependsOn(tasks.named("npmSetup"))
    script.set(extractProbeScript.asFile)
    args.set(listOf(probeSource.asFile.absolutePath, extractedProbe.get().asFile.absolutePath))
    ignoreExitValue.set(false)
    inputs.file(probeSource)
    inputs.file(extractProbeScript)
    outputs.file(extractedProbe)
  }

val lintProbeJs =
  tasks.register<NpxTask>("lintProbeJs") {
    group = "verification"
    description = "Lints the extracted e2e probe script (Java text blocks hide JavaScript defects)."
    dependsOn(tasks.named("npmInstall"), extractProbeJs)
    command.set("eslint")
    args.set(
      listOf(
        "--no-config-lookup",
        "--config",
        "eslint.probe.config.mjs",
        extractedProbe.get().asFile.absolutePath,
      ),
    )
    ignoreExitValue.set(false)
    inputs.file(extractedProbe)
    inputs.file("eslint.probe.config.mjs")
  }

val lintHtmlScript = layout.projectDirectory.file("scripts/lint-html.mjs")

val lintHtml =
  tasks.register<NodeTask>("lintHtml") {
    group = "verification"
    description =
      "Lints Thymeleaf HTML templates with HTMLHint's rules (strict; fails the build on findings)."
    dependsOn(tasks.named("npmInstall"))
    script.set(lintHtmlScript.asFile)
    ignoreExitValue.set(false)
    inputs.files(fileTree("src/main/resources/templates") { include("**/*.html") })
    inputs.file(lintHtmlScript)
    inputs.file("package.json")
    inputs.file(".htmlhintrc")
  }

val testLintHtml =
  registerNodeScriptTest(
    "testLintHtml",
    "Proves the template lint finds every template and reports HTMLHint findings per file.",
    "scripts/lint-html.test.mjs",
    "npmInstall",
  ) {
    inputs.file(lintHtmlScript)
    inputs.file(layout.projectDirectory.file(".htmlhintrc"))
  }

val lintJs =
  tasks.register<NpxTask>("lintJs") {
    group = "verification"
    description =
      "Lints the browser scripts and the Node scripts with ESLint (strict; fails on findings)."
    dependsOn(tasks.named("npmInstall"))
    command.set("eslint")
    args.set(listOf("src/main/resources/static/js/**/*.js", "scripts/**/*.mjs"))
    ignoreExitValue.set(false)
    inputs.files(fileTree("src/main/resources/static/js") { include("**/*.js") })
    inputs.files(fileTree("scripts") { include("**/*.mjs") })
    inputs.file("package.json")
    inputs.file("eslint.config.mjs")
    inputs.file("module-ratchet.json")
  }

val prettierTargets =
  listOf(
    "src/main/resources/static/css/**/*.css",
    "src/main/resources/static/js/**/*.js",
    "types/**/*.d.ts",
    "scripts/**/*.mjs",
    "../keycloak-theme/krt-theme/**/*.{css,js}",
    "../docs/exchange/assets/**/*.{css,js}",
  )

val prettierApply =
  tasks.register<NpxTask>("prettierApply") {
    group = "formatting"
    description = "Reformats the repository's hand-written CSS/JS in place with Prettier."
    dependsOn(tasks.named("npmInstall"))
    command.set("prettier")
    args.set(listOf("--write") + prettierTargets)
    ignoreExitValue.set(false)
  }

val prettierCheck =
  tasks.register<NpxTask>("prettierCheck") {
    group = "verification"
    description = "Checks the repository's CSS/JS formatting with Prettier (fails on findings)."
    dependsOn(tasks.named("npmInstall"))
    mustRunAfter(prettierApply)
    command.set("prettier")
    args.set(listOf("--check") + prettierTargets)
    ignoreExitValue.set(false)
    inputs.files(fileTree("src/main/resources/static/css") { include("**/*.css") })
    inputs.files(
      fileTree("src/main/resources/static/js") {
        include("**/*.js")
        exclude("vendor/**")
      },
    )
    inputs.files(fileTree("types") { include("**/*.d.ts") })
    inputs.files(fileTree("scripts") { include("**/*.mjs") })
    inputs.files(
      fileTree(layout.settingsDirectory.dir("keycloak-theme/krt-theme")) {
        include("**/*.css", "**/*.js")
      },
    )
    inputs.files(
      fileTree(layout.settingsDirectory.dir("docs/exchange/assets")) {
        include("**/*.css", "**/*.js")
      },
    )
    inputs.file("package.json")
    inputs.file(layout.settingsDirectory.file(".prettierrc.json"))
    inputs.file(layout.settingsDirectory.file(".editorconfig"))
    inputs.file(".prettierignore")
  }

tasks.named("spotlessCheck") { dependsOn(prettierCheck) }

tasks.named("spotlessApply") { dependsOn(prettierApply) }

val openApiSpec = layout.settingsDirectory.file("backend/src/main/resources/api/openapi.json")
val generatedWireRecords = layout.buildDirectory.dir("generated/wire-records")
val generateWireRecords =
  tasks.register<GenerateWireRecords>("generateWireRecords") {
    group = "build"
    description = "Generates the pilot frontend wire records from the backend OpenAPI contract."
    openApiFile.set(openApiSpec)
    outputDirectory.set(generatedWireRecords)
  }

sourceSets.named("main") { java.srcDir(generateWireRecords) }

val generatedApiTypes = layout.buildDirectory.file("generated/ts/api.d.ts")

val generateApiTypesScript = layout.projectDirectory.file("scripts/gen-api-types.mjs")

val generateApiTypes =
  tasks.register<NodeTask>("generateApiTypes") {
    group = "build"
    description =
      "Generates TypeScript types for the backend DTOs from the OpenAPI spec (build output)."
    dependsOn(tasks.named("npmSetup"))
    script.set(generateApiTypesScript.asFile)
    args.set(listOf(openApiSpec.asFile.absolutePath, generatedApiTypes.get().asFile.absolutePath))
    ignoreExitValue.set(false)
    inputs.file(openApiSpec)
    inputs.file(generateApiTypesScript)
    outputs.file(generatedApiTypes)
  }

val typecheckJs =
  tasks.register<NpxTask>("typecheckJs") {
    group = "verification"
    description =
      "Type-checks every browser script with tsc --noEmit (strict, checkJs, noImplicitAny; fails on findings)."
    dependsOn(tasks.named("npmInstall"), generateApiTypes)
    command.set("tsc")
    args.set(listOf("-p", "tsconfig.json"))
    ignoreExitValue.set(false)
    inputs.files(
      fileTree("src/main/resources/static/js") {
        include("**/*.js")
        exclude("vendor/**")
      },
    )
    inputs.files(fileTree("types") { include("**/*.d.ts") })
    inputs.file(generatedApiTypes)
    inputs.file("package.json")
    inputs.file("tsconfig.json")
  }

val testTypecheckRatchet =
  registerNodeScriptTest(
    "testTypecheckRatchet",
    "Holds the type-check ratchet: every script has a domain, the strict options stay on, and the ratchet fires on planted trees.",
    "scripts/typecheck-ratchet.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/typecheck-ratchet.mjs"))
    inputs.file(layout.projectDirectory.file("typecheck-ratchet.json"))
    inputs.file(layout.projectDirectory.file("tsconfig.json"))
    inputs.files(
      fileTree("src/main/resources/static/js") {
        include("*.js")
      },
    )
  }

val testGenApiTypes =
  registerNodeScriptTest(
    "testGenApiTypes",
    "Regression tests for the OpenAPI -> .d.ts emitter (scripts/gen-api-types.mjs).",
    "scripts/gen-api-types.test.mjs",
    "npmSetup",
  ) {
    inputs.file(generateApiTypesScript)
  }

val testLiveSyncJs =
  registerNodeScriptTest(
    "testLiveSyncJs",
    "Regression tests for the live-sync socket script (static/js/kernel/krt-live-sync.js).",
    "scripts/krt-live-sync.test.mjs",
    "npmSetup",
  ) {
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-live-sync.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-unsaved-marks.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/joborder/orders-money-preview.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-live-sync-marks.js"),
    )
  }

val testDashboardWidgetsJs =
  registerNodeScriptTest(
    "testDashboardWidgetsJs",
    "Regression tests for the marks a dashboard joins its live rooms with.",
    "scripts/dashboard-widgets.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/dashboard/dashboard-widgets.js"),
    )
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testUnsavedChangesJs =
  registerNodeScriptTest(
    "testUnsavedChangesJs",
    "Regression tests for the per-form unsaved mark of the unsaved-changes guard (REQ-FE-024).",
    "scripts/unsaved-changes.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/unsaved-changes.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-unsaved-marks.js"),
    )
  }

val testDraftsJs =
  registerNodeScriptTest(
    "testDraftsJs",
    "Regression tests for the tab-scoped form drafts: store, snapshot, row-count adapter and page wiring (REQ-FE-041).",
    "scripts/krt-drafts.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    listOf(
        "krt-drafts.js",
        "krt-draft-store.js",
        "krt-draft-snapshot.js",
        "krt-draft-rows.js",
        "krt-draft-dialog.js",
        "krt-draft-lead.js",
        "krt-unsaved-marks.js",
      )
      .forEach {
        inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/$it"))
      }
  }

val testOrderItemDraftsJs =
  registerNodeScriptTest(
    "testOrderItemDraftsJs",
    "Regression tests for the item lines of a job-order create draft (REQ-FE-041).",
    "scripts/order-item-drafts.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/joborder/order-item-drafts.js"),
    )
  }

val testMissionCreateDraftJs =
  registerNodeScriptTest(
    "testMissionCreateDraftJs",
    "Regression tests for the template link and planning rows of a mission create draft (REQ-FE-041).",
    "scripts/mission-create-draft.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/mission/mission-create-draft.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/mission/mission-draft-rows.js"),
    )
  }

val testMissionTemplateDraftJs =
  registerNodeScriptTest(
    "testMissionTemplateDraftJs",
    "Regression tests for the shown parts and planning rows of a mission template draft (REQ-FE-041).",
    "scripts/mission-template-draft.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/mission/mission-template-draft.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/mission/mission-draft-rows.js"),
    )
  }

val testMissionTemplatesJs =
  registerNodeScriptTest(
    "testMissionTemplatesJs",
    "Regression tests for the live list of the mission templates (REQ-FE-015).",
    "scripts/mission-templates.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/mission/mission-templates.js"),
    )
  }

val testMissionPlanningRowsDraftJs =
  registerNodeScriptTest(
    "testMissionPlanningRowsDraftJs",
    "Regression tests for the unit rows of a mission draft: the hint naming a refused ship type survives save and restore (REQ-FE-041).",
    "scripts/mission-planning-rows-draft.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(
      fileTree("src/main/resources/static/js") {
        include(
          "mission/mission-planning-rows.js",
          "mission/mission-template-draft.js",
          "mission/mission-create-draft.js",
          "mission/mission-draft-rows.js",
          "kernel/krt-current-option.js",
          "kernel/krt-form-hint.js",
        )
      },
    )
  }

val testRefineryEditDraftJs =
  registerNodeScriptTest(
    "testRefineryEditDraftJs",
    "Regression tests for the good rows and changed parts of a refinery-order edit draft (REQ-FE-041).",
    "scripts/refinery-order-edit-draft.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/refinery/refinery-order-edit-draft.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-draft-flags.js"),
    )
  }

val testMiniDomJs =
  registerNodeScriptTest(
    "testMiniDomJs",
    "Tests of the small document the node tests of page scripts draw into.",
    "scripts/mini-dom.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
  }

val testKrtPatchJs =
  registerNodeScriptTest(
    "testKrtPatchJs",
    "Tests of the redraw in place: elements matched by their id and a field being typed in.",
    "scripts/krt-patch.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testKrtFetchReadJs =
  registerNodeScriptTest(
    "testKrtFetchReadJs",
    "Regression tests for the one read path, krtFetch.get / getJson (REQ-FE-031), and the unsaved mark a save clears (REQ-FE-024).",
    "scripts/krt-fetch-read.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-fetch.js"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-unsaved-marks.js"),
    )
  }

val testMaintenanceJs =
  registerNodeScriptTest(
    "testMaintenanceJs",
    "Regression tests for the maintenance banner and its probe, the transport's calls into it and the error toast it silences (REQ-FE-040).",
    "scripts/krt-maintenance.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-maintenance.js"),
    )
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-fetch.js"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/focus-return.js"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/toast.js"))
  }

val testKrtMapSymbolsJs =
  registerNodeScriptTest(
    "testKrtMapSymbolsJs",
    "Tests of the map symbols a script puts behind place names: redraws, long lists, failed and late answers.",
    "scripts/krt-map-symbols.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-html.js"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-map-symbols.js"),
    )
  }

val testLastWishJs =
  registerNodeScriptTest(
    "testLastWishJs",
    "Tests that only the last of several openings counts.",
    "scripts/last-wish.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testKrtFetchSwapPressJs =
  registerNodeScriptTest(
    "testKrtFetchSwapPressJs",
    "Regression tests for the write of krtFetch.swap: the press guard and the kept scroll position (REQ-FE-038, REQ-FE-039).",
    "scripts/krt-fetch-swap-press.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testPageSectionsJs =
  registerNodeScriptTest(
    "testPageSectionsJs",
    "Regression tests for the page-section module: write, version, re-render, broadcast and peer frame (ADR-0289).",
    "scripts/krt-page-sections.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testLockHeldJs =
  registerNodeScriptTest(
    "testLockHeldJs",
    "Tests of the answer to a write that met a held entry, and the guard over every reader of a 409 (REQ-FE-003).",
    "scripts/lock-held.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js"))
  }

val testTrustedTypesJs =
  registerNodeScriptTest(
    "testTrustedTypesJs",
    "Regression tests for the krt-html builder and the krt-fragment policy (ADR-0239).",
    "scripts/trusted-types.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-html.js"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-fetch.js"))
  }

val testClientErrorCspJs =
  registerNodeScriptTest(
    "testClientErrorCspJs",
    "Regression tests for the client-error beacon's CSP violation report (REQ-SEC-064, REQ-FE-022).",
    "scripts/client-error-csp.test.mjs",
    "npmSetup",
  ) {
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-client-error.js"),
    )
  }

val testSafeUrl =
  registerNodeScriptTest(
    "testSafeUrl",
    "Regression tests for safeSameOriginUrl, the validator between a DOM-read URL and a form action.",
    "scripts/safe-url.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/safe-url.js"))
  }

val testScrollCue =
  registerNodeScriptTest(
    "testScrollCue",
    "Tests of the faded edges of tab strips and filter chips that scroll sideways, also after a swap.",
    "scripts/krt-scroll-cue.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-scroll-cue.js"),
    )
  }

val testTableSort =
  registerNodeScriptTest(
    "testTableSort",
    "Regression tests for krtTableSort, the shared sortable table headers: value order, click cycle and aria-sort.",
    "scripts/krt-table-sort.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-table-sort.js"),
    )
  }

val testMaterialsMatrixJs =
  registerNodeScriptTest(
    "testMaterialsMatrixJs",
    "Regression tests for the price matrix: shown and last reported prices, rings, spread and keyboard (REQ-UI-014).",
    "scripts/materials-matrix.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.files(
      fileTree("src/main/resources/static/js") {
        include("catalogue/*matri*.js", "catalogue/category-filter.js", "kernel/krt-*.js")
      },
    )
  }

val testCategoryFilterJs =
  registerNodeScriptTest(
    "testCategoryFilterJs",
    "Regression tests for the category filter of the trading lists (REQ-TRADE-047).",
    "scripts/category-filter.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/catalogue/category-filter.js"),
    )
  }

val testReorderJs =
  registerNodeScriptTest(
    "testReorderJs",
    "Regression tests for krtReorder, the accessible list reorder: controls, Alt+Arrow keys, focus and announcement.",
    "scripts/krt-reorder.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-reorder.js"))
  }

val testFavouriteOrderJs =
  registerNodeScriptTest(
    "testFavouriteOrderJs",
    "Regression tests for the merge of a reordered favourites group into the stored favourites.",
    "scripts/nav-favourite-order.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/nav-favourite-order.js"),
    )
  }

val testBoardSyncJs =
  registerNodeScriptTest(
    "testBoardSyncJs",
    "Regression tests for the dashboard board reconcile: the saved-state signature and the swap decision.",
    "scripts/board-sync.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/dashboard/board-sync.js"),
    )
  }

val testBankLiveSyncJs =
  registerNodeScriptTest(
    "testBankLiveSyncJs",
    "Regression tests for the bank forms' live-sync publish matrix and its placeholder topics.",
    "scripts/bank-livesync.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/bank/bank-livesync.js"),
    )
  }

val testMemberRolesJs =
  registerNodeScriptTest(
    "testMemberRolesJs",
    "Regression tests for the member page's role tab: confirm, write, revert and refusal message.",
    "scripts/member-roles.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/identity/member-roles.js"),
    )
  }

val testHomeLocationJs =
  registerNodeScriptTest(
    "testHomeLocationJs",
    "Regression tests for the member's home-location page: the relocation summary, the way on into the tool and a refusal, never a navigation by itself.",
    "scripts/home-location.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/patchchange/home-location.js"),
    )
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/patchchange/home-location-common.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/patchchange/patch-change-messages.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-i18n.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-number-format.js"),
    )
  }

val testOrderMoneyRecoveryJs =
  registerNodeScriptTest(
    "testOrderMoneyRecoveryJs",
    "Checks order money retries against their staged identity and authoritative outcome.",
    "scripts/order-money-recovery.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(
      layout.projectDirectory.file(
        "src/main/resources/static/js/joborder/orders-money-recovery.js",
      ),
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-conflict.js"),
    )
  }

val testOrdersMoneyBankJs =
  registerNodeScriptTest(
    "testOrdersMoneyBankJs",
    "Regression tests for the order money editors' Bank account choice: the opening suggestion survives a live refresh, a member's choice is never replaced.",
    "scripts/orders-money-bank.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/joborder/orders-money-bank.js"),
    )
  }

val testOrdersMoneyPlayerBankJs =
  registerNodeScriptTest(
    "testOrdersMoneyPlayerBankJs",
    "Regression tests for the Bank form of an order movement: a handover deposits into a designated account, a handover to a person explains why it has no Bank form, a collection deposits into the picked position and a designated account transfers a personal receipt back, none naming a custodian, and a live account refresh keeps the picked position.",
    "scripts/orders-money-player-bank.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/joborder/orders-money-player-bank.js",
      ),
    )
  }

val testOrdersMoneyAccountMovementJs =
  registerNodeScriptTest(
    "testOrdersMoneyAccountMovementJs",
    "Regression tests for the Order-account route of a requester handover: it needs no holder or custodian, books a designated account as the account-only transfer and pays a person as a reported withdrawal.",
    "scripts/orders-money-account-movement.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/joborder/orders-money-account-movement.js",
      ),
    )
  }

val testOrdersMoneyShortfallJs =
  registerNodeScriptTest(
    "testOrdersMoneyShortfallJs",
    "Regression tests for the movement preview's blocked-save notice: a source short of the order's money says why saving is blocked, points at an offered top-up and, for an Order account position, names the personal holders.",
    "scripts/orders-money-shortfall.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/joborder/orders-money-shortfall.js",
      ),
    )
  }

val testBankConfirmModalJs =
  registerNodeScriptTest(
    "testBankConfirmModalJs",
    "Regression tests for the Bank confirmation modal's custodian choice: a linked deposit or withdrawal without a custodian asks the confirmer for one.",
    "scripts/bank-confirm-modal.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/bank/bank-confirm-modal.js"),
    )
  }

val testOrdersMoneyCommitmentsJs =
  registerNodeScriptTest(
    "testOrdersMoneyCommitmentsJs",
    "Regression tests for the money commitment dialog: Enter in the amount saves it, and only its own button ends the commitment.",
    "scripts/orders-money-commitments.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/browser-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/joborder"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/templates/joborder/fragments/order-money-commitments.html",
      ),
    )
  }

val testConfirmDialogJs =
  registerNodeScriptTest(
    "testConfirmDialogJs",
    "Regression tests for the KRT confirmation dialog: the keys, the focus, two questions at once and a question whose dialog closes.",
    "scripts/krt-confirm.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/browser-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testDialogFocusJs =
  registerNodeScriptTest(
    "testDialogFocusJs",
    "Tests of where a dialog opens: one that only asks on its cancel button, one that is filled in on its first field; holds every template and script to it.",
    "scripts/krt-dialog-focus.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/browser-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates"))
  }

val testShortcutsJs =
  registerNodeScriptTest(
    "testShortcutsJs",
    "Regression tests for the navigation shortcuts Alt+1 to Alt+9 and Alt+0: digit-row key matching and the per-slot decision.",
    "scripts/krt-shortcuts.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-shortcuts.js"),
    )
  }

val testNavRailJs =
  registerNodeScriptTest(
    "testNavRailJs",
    "Regression tests for the icon rail: a rail item that survives a navigation refresh is bound once, the shield keeps its name.",
    "scripts/nav-rail.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/nav-rail.js"))
  }

val testNavSavedRefreshJs =
  registerNodeScriptTest(
    "testNavSavedRefreshJs",
    "Tests for a navigation change once the server answered: the stored state is taken over, queued changes keep each other, a failed re-read is told.",
    "scripts/nav-saved-refresh.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    listOf(
        "dataset-version",
        "krt-fetch",
        "nav-edit",
        "nav-favourite-order",
        "nav-favourites",
        "nav-order",
        "nav-preferences",
        "nav-reset",
        "nav-tabbar",
      )
      .forEach {
        inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/$it.js"))
      }
  }

val testNavToggleNamesJs =
  registerNodeScriptTest(
    "testNavToggleNamesJs",
    "Tests for the star and the start-page button: a press changes the state, never the name.",
    "scripts/nav-toggle-names.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/nav-favourites.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/nav-start-page.js"),
    )
  }

val testSearchJs =
  registerNodeScriptTest(
    "testSearchJs",
    "Regression tests for the tolerant menu search, the quick-access ranking and the frequent-use decay and the empty-state de-duplication.",
    "scripts/krt-search.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-search.js"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-frequent.js"))
  }

val testPaletteEntitySearchJs =
  registerNodeScriptTest(
    "testPaletteEntitySearchJs",
    "Tests of the quick access's entity search: the kinds it asks for and what a hit says.",
    "scripts/krt-palette-entity-search.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testNumberFormatJs =
  registerNodeScriptTest(
    "testNumberFormatJs",
    "Regression tests for the number field formatting: separators per language, sign, decimals, caret and separator deletes.",
    "scripts/krt-number-format.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-number-format.js"),
    )
  }

val testNumberInputSwapJs =
  registerNodeScriptTest(
    "testNumberInputSwapJs",
    "Regression tests for the number fields of a swapped-in fragment: enhanced before any krt:swapped handler runs.",
    "scripts/krt-number-input-swap.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-number-input.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-number-format.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-exact-whole-input.js"),
    )
  }

val testLocalisedNameJs =
  registerNodeScriptTest(
    "testLocalisedNameJs",
    "Regression tests for the catalogue name a script shows under the game-text language policy.",
    "scripts/krt-localised-name.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-localised-name.js"),
    )
  }

val testRowFocusJs =
  registerNodeScriptTest(
    "testRowFocusJs",
    "Regression tests for the focus on an added form row: the scroll, the first editable control and reduced motion.",
    "scripts/krt-row-focus.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-row-focus.js"),
    )
  }

val testTabStripsJs =
  registerNodeScriptTest(
    "testTabStripsJs",
    "Regression tests for the tab strips: the current tab in view and wide tabs, also after a swap.",
    "scripts/krt-tab-strips.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-tab-strips.js"),
    )
  }

val testTabStripPagesJs =
  registerNodeScriptTest(
    "testTabStripPagesJs",
    "Tests that every page which chooses its tab in the browser brings it into view (REQ-UI-009).",
    "scripts/tab-strip-pages.test.mjs",
    "npmSetup",
  ) {
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js"))
  }

val testInventoryNoteModalJs =
  registerNodeScriptTest(
    "testInventoryNoteModalJs",
    "Regression tests for the message after a refused note of an inventory entry.",
    "scripts/inventory-note-modal.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/inventory/inventory-note-modal.js",
      ),
    )
  }

val dialogPressSources =
  files(
    "src/main/resources/static/js/kernel/last-wish.js",
    "src/main/resources/static/js/kernel/own-dialog.js",
    "src/main/resources/static/js/kernel/run-once.js",
  )

val loadoutPageSources =
  files(
    "scripts/browser-page.mjs",
    "scripts/flatten-module.mjs",
    "scripts/loadout-page.mjs",
    fileTree("src/main/resources/static/js/kernel"),
    fileTree("src/main/resources/static/js/loadout"),
  )

val testShipLoadoutsJs =
  registerNodeScriptTest(
    "testShipLoadoutsJs",
    "Regression tests for the loadout page: the name dialog after a conflict, the focus and the heading.",
    "scripts/ship-loadouts.test.mjs",
    "npmSetup",
  ) {
    inputs.files(loadoutPageSources)
  }

val testShipLoadoutDraftJs =
  registerNodeScriptTest(
    "testShipLoadoutDraftJs",
    "Regression tests for the unsaved state of the loadout page: edits, a refused save, refreshes and discarding.",
    "scripts/ship-loadout-draft.test.mjs",
    "npmSetup",
  ) {
    inputs.files(loadoutPageSources)
  }

val testShipLoadoutHandsJs =
  registerNodeScriptTest(
    "testShipLoadoutHandsJs",
    "Regression tests for typing, pressing and dialogs on the loadout page while answers are under way, late or lost.",
    "scripts/ship-loadout-hands.test.mjs",
    "npmSetup",
  ) {
    inputs.files(loadoutPageSources)
  }

val testDialogPressesJs =
  registerNodeScriptTest(
    "testDialogPressesJs",
    "Regression tests for the openings of a dialog, the last press that waits, the run that happens once and the focus after a dialog or a question.",
    "scripts/dialog-presses.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/browser-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testShipLoadoutNotesJs =
  registerNodeScriptTest(
    "testShipLoadoutNotesJs",
    "Regression tests for the notes and the move dialog of the loadout page.",
    "scripts/ship-loadout-notes.test.mjs",
    "npmSetup",
  ) {
    inputs.files(loadoutPageSources)
  }

val testShipLoadoutValuesJs =
  registerNodeScriptTest(
    "testShipLoadoutValuesJs",
    "Regression tests for the values bar and the report of a wrong value of the loadout page.",
    "scripts/ship-loadout-values.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(dialogPressSources)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/loadout"))
  }

val testLoadoutLinesJs =
  registerNodeScriptTest(
    "testLoadoutLinesJs",
    "Regression tests for the lines that lead to other members' loadouts.",
    "scripts/loadout-lines.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(
      layout.projectDirectory.file("src/main/resources/static/js/loadout/loadout-lines.js"),
      layout.projectDirectory.file("src/main/resources/static/js/loadout/loadout-places.js"),
    )
  }

val testHangarSquadronJs =
  registerNodeScriptTest(
    "testHangarSquadronJs",
    "Regression tests for the owner rows of the unit overview.",
    "scripts/hangar-squadron.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/hangar/hangar-squadron.js"),
    )
  }

val testMissionDetailTabsJs =
  registerNodeScriptTest(
    "testMissionDetailTabsJs",
    "Regression tests for the tab of the loadouts on the mission page.",
    "scripts/mission-detail-tabs.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(
      layout.projectDirectory.file("src/main/resources/static/js/mission/mission-detail-tabs.js"),
      layout.projectDirectory.file("src/main/resources/static/js/mission/mission-hooks.js"),
    )
  }

val testMissionLoadoutsJs =
  registerNodeScriptTest(
    "testMissionLoadoutsJs",
    "Regression tests for the loadouts of a mission's ships.",
    "scripts/mission-loadouts.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.files(
      layout.projectDirectory.file("src/main/resources/static/js/loadout/mission-loadouts.js"),
      layout.projectDirectory.file("src/main/resources/static/js/loadout/loadout-places.js"),
    )
  }

val testLoadoutWindowJs =
  registerNodeScriptTest(
    "testLoadoutWindowJs",
    "Regression tests for the window that shows a loadout to someone who cannot edit it.",
    "scripts/loadout-window.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(dialogPressSources)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/loadout"))
  }

val testLoadoutSharingJs =
  registerNodeScriptTest(
    "testLoadoutSharingJs",
    "Regression tests for sharing a loadout and for what administrators do about reports and bans.",
    "scripts/loadout-sharing.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(dialogPressSources)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/loadout"))
  }

val testSharedLoadoutJs =
  registerNodeScriptTest(
    "testSharedLoadoutJs",
    "Regression tests for the page of a shared loadout: the comparison, taking over and reporting.",
    "scripts/shared-loadout.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(dialogPressSources)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/loadout"))
  }

val testOpenCodeJs =
  registerNodeScriptTest(
    "testOpenCodeJs",
    "Regression tests for the form that opens a share code.",
    "scripts/open-code.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-share-code.js"),
      layout.projectDirectory.file("src/main/resources/static/js/sharing/open-code.js"),
    )
  }

val testRefusedShipTypesJs =
  registerNodeScriptTest(
    "testRefusedShipTypesJs",
    "Regression tests for template units of a ship type missions refuse: the editor chip and the create draft without the type.",
    "scripts/mission-refused-ship-types.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/mission/mission-refused-ship-types.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-localised-name.js"),
    )
  }

val testMissionTemplateSourceJs =
  registerNodeScriptTest(
    "testMissionTemplateSourceJs",
    "Regression tests for the template editor's start from a mission: times of day in the viewer's zone and units of a refused ship type without the type.",
    "scripts/mission-template-source.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/mission/mission-template-source.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/mission/mission-refused-ship-types.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-localised-name.js"),
    )
  }

val testNotificationBellLabelJs =
  registerNodeScriptTest(
    "testNotificationBellLabelJs",
    "Regression tests for the notification bell's accessible name: the unread count, the 99+ cap and the plain label.",
    "scripts/notification-bell-label.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/notification/notification-bell-label.js",
      ),
    )
  }

val testBlueprintStatsJs =
  registerNodeScriptTest(
    "testBlueprintStatsJs",
    "Regression tests for the blueprint recipe's stat values: quality factor, base times factor and the unit-aware text.",
    "scripts/blueprint-stats.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/personalinventory/personal-inventory-blueprint-stats.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/personalinventory/personal-inventory-blueprint-metadata.js",
      ),
    )
  }

val testBlueprintWeaponModesJs =
  registerNodeScriptTest(
    "testBlueprintWeaponModesJs",
    "Regression tests for the blueprint recipe's fire-mode lines: their key, the values per projectile and per discharge, and an entry without values.",
    "scripts/blueprint-weapon-modes.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/personalinventory/personal-inventory-blueprint-stats.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/personalinventory/personal-inventory-blueprint-weapon-modes.js",
      ),
    )
  }
val testBlueprintQualityRequestJs =
  registerNodeScriptTest(
    "testBlueprintQualityRequestJs",
    "Regression tests for the blueprint recipe's request of values at crafting qualities: the groups a branch counts and the positions that send a quality.",
    "scripts/blueprint-quality-request.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/personalinventory/personal-inventory-blueprint-quality-request.js",
      ),
    )
  }
val testBlueprintEvidenceJs =
  registerNodeScriptTest(
    "testBlueprintEvidenceJs",
    "Regression tests for the mark of an estimated value in the blueprint recipe: which values carry it and its assumption.",
    "scripts/blueprint-evidence.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(
      fileTree("src/main/resources/static/js/personalinventory") {
        include("personal-inventory-blueprint-*.js")
      },
    )
  }
val testCatalogueAdminJs =
  registerNodeScriptTest(
    "testCatalogueAdminJs",
    "Regression tests for the P4K catalogue admin pages: the storage-place name, read ordering, peer sync and the item hide.",
    "scripts/catalogue-admin.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/catalogue"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-busy.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-localised-name.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-map-symbols.js"),
    )
  }

val testP4kJobPollJs =
  registerNodeScriptTest(
    "testP4kJobPollJs",
    "Tests of the P4K import's job poll: when it reads the list, what ends it and which answer counts.",
    "scripts/p4k-job-poll.test.mjs",
    "npmSetup",
  ) {
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/catalogue/p4k-job-poll.js"),
    )
  }

val testP4kLostAnswerJs =
  registerNodeScriptTest(
    "testP4kLostAnswerJs",
    "Tests of what the P4K import page shows after an upload or an APPLY without an answer, with the real transport, maintenance mode and toasts.",
    "scripts/p4k-lost-answer.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/catalogue"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testShipTypePickerJs =
  registerNodeScriptTest(
    "testShipTypePickerJs",
    "Regression tests for the hangar dialogs' ship-type picker: the manufacturer filter and mark.",
    "scripts/ship-type-picker.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/hangar/ship-type-picker.js"),
    )
  }

val testListFilterJs =
  registerNodeScriptTest(
    "testListFilterJs",
    "Regression tests for the kernel's list filter form: the paused search, the instant controls and the empty state's reset, each swapped in place.",
    "scripts/krt-list-filter.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-list-filter.js"),
    )
  }

val testLocationFilterJs =
  registerNodeScriptTest(
    "testLocationFilterJs",
    "Regression tests for the shared location filter: a swapped list brings its places along and the control keeps the choice.",
    "scripts/krt-location-filter.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-location-filter.js"),
    )
  }

val testHangarPageJs =
  registerNodeScriptTest(
    "testHangarPageJs",
    "Regression tests for the page of the own ships: the actions on the whole hangar follow the fleet's size, and a write keeps the list's filters.",
    "scripts/hangar-page.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/hangar/hangar.js"),
    )
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/hangar/hangar-list.js"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/hangar/member-hangar.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-live-sync.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-live-sync-marks.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-unsaved-marks.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/hangar/ship-loadout-loss.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-page-sections.js"),
    )
  }

val testPersonalInventoryWritesJs =
  registerNodeScriptTest(
    "testPersonalInventoryWritesJs",
    "Regression tests for the writes of the personal inventory: each reloads the list under its place, search and page (REQ-INV-076).",
    "scripts/personal-inventory-writes.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/personalinventory/personal-inventory.js",
      ),
    )
  }

val testRefineryOrdersFilterJs =
  registerNodeScriptTest(
    "testRefineryOrdersFilterJs",
    "Regression tests for the remembered filter of the refinery list: segment, own orders and place (REQ-REFINERY-031).",
    "scripts/refinery-orders-filter.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/refinery/refinery-orders-index.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-location-filter.js"),
    )
  }

val testReputationUnitJs =
  registerNodeScriptTest(
    "testReputationUnitJs",
    "Regression tests for the reputation tab Org-Einheit: the scope's ladder as the minimum, the folded holders, and a re-render that keeps both.",
    "scripts/reputation-unit.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/reputation/reputation-unit.js"),
    )
  }

val testFlightAdjustJs =
  registerNodeScriptTest(
    "testFlightAdjustJs",
    "Tests the timeline of a flight and the undo the server holds.",
    "scripts/flight-adjust.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightEditsJs =
  registerNodeScriptTest(
    "testFlightEditsJs",
    "Tests of the edits of a flight: marks, new prices, ships and an edit the flight outran (REQ-TRADE-141, REQ-TRADE-146).",
    "scripts/flight-edits.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightEndJs =
  registerNodeScriptTest(
    "testFlightEndJs",
    "Tests the last stop of a flight, its end screen and building on from there.",
    "scripts/flight-end.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightEntryJs =
  registerNodeScriptTest(
    "testFlightEntryJs",
    "Tests the ended flights on the page Routen and planning one anew.",
    "scripts/flight-entry.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightFocusJs =
  registerNodeScriptTest(
    "testFlightFocusJs",
    "Tests what a redraw of a flight leaves to the member: the focus, typed values and what is said aloud.",
    "scripts/flight-focus.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightLayerJs =
  registerNodeScriptTest(
    "testFlightLayerJs",
    "Tests how the flight view opens and closes over a page.",
    "scripts/flight-layer.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
  }

val testFlightMapJs =
  registerNodeScriptTest(
    "testFlightMapJs",
    "Tests of the small map in the flight view (REQ-TRADE-190).",
    "scripts/flight-map.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
  }

val testFlightNextJs =
  registerNodeScriptTest(
    "testFlightNextJs",
    "Tests of the way from the end of a flight to the next plan.",
    "scripts/flight-next.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testFlightPaceJs =
  registerNodeScriptTest(
    "testFlightPaceJs",
    "Tests that the writes of a flight wait for each other and its buttons rest after a change.",
    "scripts/flight-pace.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
  }

val testFlightOutageJs =
  registerNodeScriptTest(
    "testFlightOutageJs",
    "Tests what a flight says while the server is out of reach (REQ-TRADE-156, REQ-FE-040).",
    "scripts/flight-outage.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightRandomJs =
  registerNodeScriptTest(
    "testFlightRandomJs",
    "Runs random writes to a flight over a bad net (REQ-TRADE-156).",
    "scripts/flight-random.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-model.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testFlightSeenJs =
  registerNodeScriptTest(
    "testFlightSeenJs",
    "Tests that every write of a flight is about what the member saw (REQ-TRADE-158, REQ-TRADE-159).",
    "scripts/flight-seen.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightStartJs =
  registerNodeScriptTest(
    "testFlightStartJs",
    "Tests of the start of a flight and of the bar every page shows while the member flies (REQ-TRADE-134, REQ-TRADE-135, REQ-TRADE-161).",
    "scripts/flight-start.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightStoreJs =
  registerNodeScriptTest(
    "testFlightStoreJs",
    "Tests of what a page holds of the member's flight and how it writes to it (REQ-TRADE-143, REQ-TRADE-144).",
    "scripts/flight-store.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testFlightTakeOffJs =
  registerNodeScriptTest(
    "testFlightTakeOffJs",
    "Tests that a flight can be started again on every page once none shows (REQ-TRADE-135).",
    "scripts/flight-take-off.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mission-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightTicksJs =
  registerNodeScriptTest(
    "testFlightTicksJs",
    "Tests of the stop of a flight: ticks, traded values, the plan that follows and giving up (REQ-TRADE-156, REQ-TRADE-158).",
    "scripts/flight-ticks.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightWriteBackJs =
  registerNodeScriptTest(
    "testFlightWriteBackJs",
    "Tests storing the route of a flight by the right on its source.",
    "scripts/flight-write-back.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testFlightViewJs =
  registerNodeScriptTest(
    "testFlightViewJs",
    "Tests of the flight view: the leg, the stop, what follows and a reader's view (REQ-TRADE-155, REQ-TRADE-157).",
    "scripts/flight-view.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testRouteRequestJs =
  registerNodeScriptTest(
    "testRouteRequestJs",
    "Tests of the route planner's working request: defaults, rules, summaries and what the browser keeps.",
    "scripts/route-request.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteJobJs =
  registerNodeScriptTest(
    "testRouteJobJs",
    "Tests of following a route job and of its status line.",
    "scripts/route-job.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteResultJs =
  registerNodeScriptTest(
    "testRouteResultJs",
    "Tests of a shown route: figures, warnings, timeline, stop index and deviations.",
    "scripts/route-result.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteAddStopJs =
  registerNodeScriptTest(
    "testRouteAddStopJs",
    "Tests of adding a stop to a route.",
    "scripts/route-add-stop.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteBuildJs =
  registerNodeScriptTest(
    "testRouteBuildJs",
    "Tests of building a route stop by stop.",
    "scripts/route-build.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteCandidatesJs =
  registerNodeScriptTest(
    "testRouteCandidatesJs",
    "Tests of the ranked terminals for one more stop.",
    "scripts/route-candidates.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteChangesJs =
  registerNodeScriptTest(
    "testRouteChangesJs",
    "Tests of what an edit step changed.",
    "scripts/route-changes.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteEditorJs =
  registerNodeScriptTest(
    "testRouteEditorJs",
    "Tests of the edit steps of a route.",
    "scripts/route-editor.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteHistoryJs =
  registerNodeScriptTest(
    "testRouteHistoryJs",
    "Tests of the edit history of a tab.",
    "scripts/route-history.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteMarksJs =
  registerNodeScriptTest(
    "testRouteMarksJs",
    "Tests of the marks at a stop and its other commodities.",
    "scripts/route-marks.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteRatingsJs =
  registerNodeScriptTest(
    "testRouteRatingsJs",
    "Tests of the members' reports about stops.",
    "scripts/route-ratings.test.mjs",
    "npmSetup",
  ) {
    inputs.files(
      layout.projectDirectory.file("src/main/resources/messages_de.properties"),
      layout.projectDirectory.file("src/main/resources/messages_en.properties"),
    )
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteWriteJs =
  registerNodeScriptTest(
    "testRouteWriteJs",
    "Tests of what a member reads after a write of the route tool, on the real transport (REQ-TRADE-111, REQ-FE-040).",
    "scripts/route-write.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testRouteFactsJs =
  registerNodeScriptTest(
    "testRouteFactsJs",
    "Tests of what a page of a stored route states about it.",
    "scripts/route-facts.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteFormJs =
  registerNodeScriptTest(
    "testRouteFormJs",
    "Runs the node tests of the route form: limits on offer, kept focus and ship outfits (REQ-TRADE-017, REQ-TRADE-128)",
    "scripts/route-form.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testRoutePlannerJs =
  registerNodeScriptTest(
    "testRoutePlannerJs",
    "Runs the node tests of the planner page: expired jobs, opened routes and the status line (REQ-TRADE-050, REQ-TRADE-072)",
    "scripts/route-planner.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/lost-answers.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testRouteStoredPageJs =
  registerNodeScriptTest(
    "testRouteStoredPageJs",
    "Runs the node tests of the page of a shared route and its dialogs (REQ-TRADE-091, REQ-TRADE-108)",
    "scripts/route-stored-page.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/lost-answers.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testRouteLastPressJs =
  registerNodeScriptTest(
    "testRouteLastPressJs",
    "Runs random presses on the route pages while their reads answer late (REQ-TRADE-112)",
    "scripts/route-last-press.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/slow-backend.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testRouteEditDialogsJs =
  registerNodeScriptTest(
    "testRouteEditDialogsJs",
    "Runs the node tests of the dialogs that edit or rate a route while other answers arrive (REQ-TRADE-112)",
    "scripts/route-edit-dialogs.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/slow-backend.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testMissionRoutesPageJs =
  registerNodeScriptTest(
    "testMissionRoutesPageJs",
    "Runs the node tests of a mission's route tab as its managers and crews use it (REQ-TRADE-086, REQ-TRADE-185)",
    "scripts/mission-routes-page.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mission-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testMissionDetailHeadJs =
  registerNodeScriptTest(
    "testMissionDetailHeadJs",
    "Tests of the condensed head of a mission on the phone class (REQ-MISSION-033).",
    "scripts/mission-detail-head.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/mission/mission-detail-head.js"),
    )
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testMissionFlightJs =
  registerNodeScriptTest(
    "testMissionFlightJs",
    "Tests of a mission route's flight for its crews, its managers and its readers (REQ-TRADE-137, REQ-TRADE-162).",
    "scripts/mission-flight.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mission-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
    inputs.file(layout.projectDirectory.file("src/main/resources/messages_de.properties"))
    inputs.file(layout.projectDirectory.file("src/main/resources/messages_en.properties"))
  }

val testMissionRandomJs =
  registerNodeScriptTest(
    "testMissionRandomJs",
    "Runs random sequences on the flight of a mission over a bad net (REQ-TRADE-156, REQ-TRADE-162).",
    "scripts/mission-random.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-model.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mission-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/lost-answers.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testMissionRouteRunsJs =
  registerNodeScriptTest(
    "testMissionRouteRunsJs",
    "Runs random presses on the tile of a mission route while searches are refused and plans are stored (REQ-TRADE-112)",
    "scripts/mission-route-runs.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/slow-backend.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testRouteListPagesJs =
  registerNodeScriptTest(
    "testRouteListPagesJs",
    "Runs the node tests of the pages of the stored routes and the stop ratings (REQ-TRADE-107, REQ-TRADE-129)",
    "scripts/route-lists-page.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/lost-answers.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
  }

val testMissionRoutesJs =
  registerNodeScriptTest(
    "testMissionRoutesJs",
    "Runs the node tests of a mission's route tab: tiles, fleet form and crew card (REQ-TRADE-112, REQ-TRADE-113)",
    "scripts/mission-routes.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteSourceJs =
  registerNodeScriptTest(
    "testRouteSourceJs",
    "Tests of writing an edited route back to its source.",
    "scripts/route-source.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteAddressJs =
  registerNodeScriptTest(
    "testRouteAddressJs",
    "Tests that an id stays one part of every address of the route tool.",
    "scripts/route-address.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteStopsJs =
  registerNodeScriptTest(
    "testRouteStopsJs",
    "Tests of the operations on a route's stops.",
    "scripts/route-stops.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

/** The texts of the starmap page as its node tests read them. */
val starmapTexts =
  files("scripts/starmap-dictionary.mjs", "src/main/resources/templates/starmap/starmap.html")

val testRouteOnMapJs =
  registerNodeScriptTest(
    "testRouteOnMapJs",
    "Tests of a stored route on the starmap: its layer, its short list, and how it opens and closes.",
    "scripts/route-on-map.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteSourcesOnMapJs =
  registerNodeScriptTest(
    "testRouteSourcesOnMapJs",
    "Tests that every page with a route leads to the starmap with its stops and state, and back (REQ-TRADE-188).",
    "scripts/route-sources-on-map.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/map-flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mission-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
  }

val testFlightOnMapJs =
  registerNodeScriptTest(
    "testFlightOnMapJs",
    "Tests of the running flight on the starmap: its layer, its list and its buttons (REQ-TRADE-194, REQ-TRADE-195).",
    "scripts/flight-on-map.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/map-flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testFlightListInViewJs =
  registerNodeScriptTest(
    "testFlightListInViewJs",
    "Tests that the list of a flight on the starmap keeps the current entry in view.",
    "scripts/flight-list-in-view.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/map-flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testMissionFlightOnMapJs =
  registerNodeScriptTest(
    "testMissionFlightOnMapJs",
    "Tests of the running flight of a mission route on the starmap and who may step it.",
    "scripts/mission-flight-on-map.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/map-flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mission-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
  }

val testRouteMapsJs =
  registerNodeScriptTest(
    "testRouteMapsJs",
    "Tests of the small maps beside a route: when they load, their fields and where they lead.",
    "scripts/route-maps.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flight-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/route-page.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/starmap/planner-map-loader.js"),
    )
    inputs.file(layout.projectDirectory.file("src/test/resources/security/route-gate-snapshot.txt"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapSmallMapJs =
  registerNodeScriptTest(
    "testStarmapSmallMapJs",
    "Tests of the drawing of a star system in a small field of another page.",
    "scripts/starmap-small-map.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-figures.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testRouteRatingsOnMapJs =
  registerNodeScriptTest(
    "testRouteRatingsOnMapJs",
    "Tests of the ratings in the place details of the starmap: who sees them and how to report.",
    "scripts/route-ratings-on-map.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapDataJs =
  registerNodeScriptTest(
    "testStarmapDataJs",
    "Tests of the starmap's data: the systems' loading order and retry, the levels, and the places by celestial body.",
    "scripts/starmap-data.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapSceneJs =
  registerNodeScriptTest(
    "testStarmapSceneJs",
    "Tests of the starmap's drawing core: layout, groups, names, the zoom of the top view and the SVG.",
    "scripts/starmap-scene.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/templates/kernel/fragments/map-symbols.html",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/templates/starmap/starmap.html"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/css/kernel/starmap.css"),
    )
  }

val testStarmapNamesJs =
  registerNodeScriptTest(
    "testStarmapNamesJs",
    "Tests of the names on the crowded levels of an export: clear of names, markers, buttons and rings.",
    "scripts/starmap-names.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-figures.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapFocusJs =
  registerNodeScriptTest(
    "testStarmapFocusJs",
    "Tests where the focus goes when a part of the starmap page changes.",
    "scripts/starmap-focus.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/mini-dom.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapGlobeJs =
  registerNodeScriptTest(
    "testStarmapGlobeJs",
    "Tests of the starmap's view 3D: turning, hiding the far side, and the scene three.js is given.",
    "scripts/starmap-globe.test.mjs",
    "npmSetup",
  ) {
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/vendor"))
  }

val testStarmapRegionJs =
  registerNodeScriptTest(
    "testStarmapRegionJs",
    "Tests of the parts of the starmap page: written only when they change, their fields as the state says.",
    "scripts/starmap-region.test.mjs",
    "npmSetup",
  ) {
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapWaysJs =
  registerNodeScriptTest(
    "testStarmapWaysJs",
    "Tests of the ways the starmap's layers draw: waypoints, arcs, exit marks and lines clear of the names.",
    "scripts/starmap-ways.test.mjs",
    "npmSetup",
  ) {
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapSearchJs =
  registerNodeScriptTest(
    "testStarmapSearchJs",
    "Tests of the starmap's search: which names find a place, and the order of the hits.",
    "scripts/starmap-search.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapShopsJs =
  registerNodeScriptTest(
    "testStarmapShopsJs",
    "Tests of the starmap's shops: the shops of a place, and the items of an open one page by page.",
    "scripts/starmap-shops.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapStockJs =
  registerNodeScriptTest(
    "testStarmapStockJs",
    "Tests of the starmap's stock: own stock and the unit's by source, and long sections page by page.",
    "scripts/starmap-stock.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapSurfaceJs =
  registerNodeScriptTest(
    "testStarmapSurfaceJs",
    "Tests of the starmap's generated surfaces: the patterns of the surface types, their colours and when they are painted.",
    "scripts/starmap-surface.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.file(layout.projectDirectory.file("src/main/resources/static/css/kernel/styles.css"))
  }

val testStarmapFilterJs =
  registerNodeScriptTest(
    "testStarmapFilterJs",
    "Tests of the starmap's filters: which places a kind or a piece of equipment leaves, and what stays.",
    "scripts/starmap-filter.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapLiveJs =
  registerNodeScriptTest(
    "testStarmapLiveJs",
    "Tests of what keeps an open starmap current: reads, rooms, changed systems and rows.",
    "scripts/starmap-live.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapMenuJs =
  registerNodeScriptTest(
    "testStarmapMenuJs",
    "Tests of the map menu: its button names the view, the choices are heard and remembered.",
    "scripts/starmap-menu.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapMovesJs =
  registerNodeScriptTest(
    "testStarmapMovesJs",
    "Tests of the movement through the starmap: keyboard, taps, zoom, pinch and the smooth movement.",
    "scripts/starmap-moves.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapStepsJs =
  registerNodeScriptTest(
    "testStarmapStepsJs",
    "Tests of the starmap page as a whole: what a key, a wheel or a click changes in map, list and breadcrumb.",
    "scripts/starmap-steps.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapMeasureJs =
  registerNodeScriptTest(
    "testStarmapMeasureJs",
    "Tests of measuring on the starmap: the chain of points, its values, its line and its controls.",
    "scripts/starmap-measure.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapExtensionsJs =
  registerNodeScriptTest(
    "testStarmapExtensionsJs",
    "Tests of what another part of the app adds to the starmap page: layer, panel, address and notes.",
    "scripts/starmap-extensions.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/starmap-page-harness.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapTextsJs =
  registerNodeScriptTest(
    "testStarmapTextsJs",
    "Tests that the starmap page hands its scripts every text they ask for.",
    "scripts/starmap-texts.test.mjs",
    "npmSetup",
  ) {
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
  }

val testSearchableSelectJs =
  registerNodeScriptTest(
    "testSearchableSelectJs",
    "Tests of the combobox: what a listener of its change event finds chosen, and a failed search.",
    "scripts/krt-searchable-select.test.mjs",
    "npmSetup",
  ) {
    inputs.files("scripts/flatten-module.mjs", "scripts/fake-form.mjs")
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testStarmapGoodFieldJs =
  registerNodeScriptTest(
    "testStarmapGoodFieldJs",
    "Tests of the starmap's field for a commodity or item with the shipped combobox and search.",
    "scripts/starmap-good-field.test.mjs",
    "npmSetup",
  ) {
    inputs.files("scripts/flatten-module.mjs", "scripts/fake-form.mjs")
    inputs.files(starmapTexts)
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testOrderCollectionLiveJs =
  registerNodeScriptTest(
    "testOrderCollectionLiveJs",
    "Tests that a transfer on an order's collection pages tells the open Lager pages and maps.",
    "scripts/order-collection-live.test.mjs",
    "npmSetup",
  ) {
    inputs.files("scripts/flatten-module.mjs", "scripts/fake-page.mjs")
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/joborder"))
  }

val testStarmapPageJs =
  registerNodeScriptTest(
    "testStarmapPageJs",
    "Tests of the starmap page: the place list, the notes on what loads or failed, and the heights of the sheet.",
    "scripts/starmap-page.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/starmap"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testLoanerMatrixJs =
  registerNodeScriptTest(
    "testLoanerMatrixJs",
    "Regression tests for the page Loaner-Matrix: the busy read, a peer change held by unsaved chips, and the message placeholders.",
    "scripts/loaner-matrix.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/catalogue"))
  }

val testLoanerPairsJs =
  registerNodeScriptTest(
    "testLoanerPairsJs",
    "Regression tests for the tab Paare: a setting written only on a press, and the keyboard and link selection of a granting type.",
    "scripts/loaner-pairs.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/catalogue"))
  }

val testTradeRouteAdminJs =
  registerNodeScriptTest(
    "testTradeRouteAdminJs",
    "Tests for the switch of the admin page Handelsrouten: the question before switching off, the echoed version and a refused save (REQ-TRADE-167).",
    "scripts/trade-route-admin.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/fake-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/traderoute"))
  }

val testLoanerTextsJs =
  registerNodeScriptTest(
    "testLoanerTextsJs",
    "Regression tests for the loaner texts: an own write keeps the other open editors' unsaved chips, a failed one its own, kept chips save against their version, and a cancel drops its draft.",
    "scripts/loaner-texts.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/catalogue"))
  }

val testShipDataConceptJs =
  registerNodeScriptTest(
    "testShipDataConceptJs",
    "Regression tests for the concept-ship override of /ship-data: the press posts state and counter, a saved one toasts and re-renders the list, and opened concept rows survive a list swap.",
    "scripts/ship-data-concept.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/catalogue/ship-data.js"),
    )
  }

val testShipDataLiveSyncJs =
  registerNodeScriptTest(
    "testShipDataLiveSyncJs",
    "Regression tests for the catalogue room on /ship-data: a catalogue frame re-renders the ship-type list and the manufacturer table, a loaners frame the list alone, a frame waits while the table holds the focus, and an own visibility toggle re-renders its list or table so the frame does not wait.",
    "scripts/ship-data-live-sync.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/catalogue/catalogue-list.js"),
    )
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/catalogue/ship-data.js"),
    )
  }

val testHiddenLoanersJs =
  registerNodeScriptTest(
    "testHiddenLoanersJs",
    "Regression tests for the loaner types a held loaner change set hides: one entry per type with its count, in name order.",
    "scripts/connected-apps-hidden-loaners.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/exchange/connected-apps-hidden-loaners.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-localised-name.js"),
    )
  }

val testConnectedAppsConfirmJs =
  registerNodeScriptTest(
    "testConnectedAppsConfirmJs",
    "Regression tests for the confirmation page of a held change set: what the member reads before and after confirming.",
    "scripts/connected-apps-confirm.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/exchange/connected-apps-confirm.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/exchange/connected-apps-hidden-loaners.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-i18n.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-localised-name.js"),
    )
  }

val testUndoLeftOutJs =
  registerNodeScriptTest(
    "testUndoLeftOutJs",
    "Regression tests for the items an undo names as lost: one line per slot or paint and the rest of a cut list.",
    "scripts/connected-apps-left-out.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/exchange/connected-apps-left-out.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-localised-name.js"),
    )
  }

val testUndoOutcomeJs =
  registerNodeScriptTest(
    "testUndoOutcomeJs",
    "Regression tests for the failed answers of an undo: an open outcome is told on the page, a refusal shows its own text.",
    "scripts/connected-apps-undo-outcome.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/exchange"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val testOwnerPickerJs =
  registerNodeScriptTest(
    "testOwnerPickerJs",
    "Tests for shared owner-picker defaults, rendering and stale responses.",
    "scripts/krt-owner-picker.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-owner-picker.js"),
    )
  }

val testOrdersDetailProductionJs =
  registerNodeScriptTest(
    "testOrdersDetailProductionJs",
    "Regression tests for the production modal's book-in org-unit picker: the preselection order, the required choice and the booking gate.",
    "scripts/orders-detail-production.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/joborder/orders-detail-production.js",
      ),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/joborder/joborder-hooks.js"),
    )
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-owner-picker.js"),
    )
  }

val testOrdersDetailInventoryJs =
  registerNodeScriptTest(
    "testOrdersDetailInventoryJs",
    "Tests of the stock a job order unfolds below a material: the symbol that opens a place's stock on the starmap.",
    "scripts/orders-detail-inventory.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(
      layout.projectDirectory.file(
        "src/main/resources/static/js/joborder/orders-detail-reports.js",
      ),
    )
    inputs.file(layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-html.js"))
    inputs.file(
      layout.projectDirectory.file("src/main/resources/static/js/kernel/krt-map-symbols.js"),
    )
  }

val testOrgUnitContextSyncJs =
  registerNodeScriptTest(
    "testOrgUnitContextSyncJs",
    "Regression tests for the cross-tab follow of the active org-unit context: the reload, the unsaved-input dialog and the reload-loop guard.",
    "scripts/org-unit-context-sync.test.mjs",
    "npmSetup",
  ) {
    inputs.file(layout.projectDirectory.file("scripts/flatten-module.mjs"))
    inputs.file(layout.projectDirectory.file("scripts/browser-page.mjs"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js/kernel"))
  }

val vendorThreeScript = layout.projectDirectory.file("scripts/vendor-three.mjs")

tasks.register<NodeTask>("vendorThree") {
  group = "build"
  description = "Minifies the installed three.js into static/js/vendor; the result is committed."
  dependsOn(tasks.named("npmInstall"))
  script.set(vendorThreeScript.asFile)
  ignoreExitValue.set(false)
  outputs.upToDateWhen { false }
}

val checkVendoredThree =
  tasks.register<NodeTask>("checkVendoredThree") {
    group = "verification"
    description = "Builds three.js again and fails when static/js/vendor differs from it."
    dependsOn(tasks.named("npmInstall"))
    script.set(vendorThreeScript.asFile)
    args.set(listOf("--check"))
    ignoreExitValue.set(false)
    inputs.file(vendorThreeScript)
    inputs.file("package-lock.json")
    inputs.files(fileTree("src/main/resources/static/js/vendor"))
  }

val testVendorThreeJs =
  registerNodeScriptTest(
    "testVendorThreeJs",
    "Proves the build of the vendored three.js rewrites its imports, reports a stale file and loads.",
    "scripts/vendor-three.test.mjs",
    "npmInstall",
  ) {
    inputs.file(vendorThreeScript)
    inputs.files(fileTree("src/main/resources/static/js/vendor"))
  }

val testEslintBans =
  registerNodeScriptTest(
    "testEslintBans",
    "Proves the ESLint transport, browser-baseline and Trusted Types sink bans fire on planted sources.",
    "scripts/eslint-bans.test.mjs",
    "npmInstall",
  ) {
    inputs.file(layout.projectDirectory.file("eslint.config.mjs"))
    inputs.file(layout.projectDirectory.file("module-ratchet.json"))
    inputs.file(layout.projectDirectory.file("package.json"))
  }

val testPageCapabilitiesJs =
  registerNodeScriptTest(
    "testPageCapabilitiesJs",
    "Checks selective page capabilities and their static module and fragment dependencies.",
    "scripts/page-capabilities.test.mjs",
  ) {
    inputs.dir(layout.projectDirectory.dir("src/main/resources/templates"))
    inputs.dir(layout.projectDirectory.dir("src/main/resources/static/js"))
  }

val repositoryRoot = layout.settingsDirectory
val exchangeDocs = repositoryRoot.dir("docs/exchange")
val markdownlintTool = repositoryRoot.dir(".github/tools/markdownlint")
val pythonExecutable =
  (findProperty("pythonExecutable") as String?)
    ?: if (System.getProperty("os.name").orEmpty().lowercase().contains("windows")) "python"
    else "python3"

val installExchangeDocsMarkdownlint =
  tasks.register<NpmTask>("installExchangeDocsMarkdownlint") {
    group = "verification"
    description =
      "Installs the pinned markdownlint-cli of the exchange-docs workflow from its lockfile."
    dependsOn(tasks.named("npmSetup"))
    workingDir.set(markdownlintTool.asFile)
    npmCommand.set(listOf("ci"))
    args.set(listOf("--ignore-scripts", "--no-audit", "--no-fund"))
    inputs.file(markdownlintTool.file("package.json"))
    inputs.file(markdownlintTool.file("package-lock.json"))
    outputs.dir(markdownlintTool.dir("node_modules"))
  }

val lintExchangeDocs =
  tasks.register<NodeTask>("lintExchangeDocs") {
    group = "verification"
    description =
      "Lints the exchange developer pages with markdownlint, as the Exchange Docs workflow does."
    dependsOn(installExchangeDocsMarkdownlint)
    script.set(markdownlintTool.file("node_modules/markdownlint-cli/markdownlint.js").asFile)
    workingDir.set(repositoryRoot.asFile)
    args.set(listOf("-c", "docs/exchange/.markdownlint.json", "docs/exchange/**/*.md"))
    ignoreExitValue.set(false)
    inputs.files(fileTree(exchangeDocs) { include("**/*.md", ".markdownlint.json") })
    outputs.upToDateWhen { false }
  }

/**
 * Registers a Python check of the Exchange Docs workflow, run from the repository root.
 *
 * @param name the task name
 * @param text the task description
 * @param arguments the script and its arguments
 */
fun exchangeDocsPython(name: String, text: String, arguments: List<String>) =
  tasks.register<Exec>(name) {
    group = "verification"
    description = text
    workingDir = repositoryRoot.asFile
    environment("PYTHONDONTWRITEBYTECODE", "1")
    commandLine(listOf(pythonExecutable) + arguments)
    inputs.files(fileTree(exchangeDocs))
    inputs.files(fileTree(repositoryRoot.dir(".github/scripts")) { include("*exchange*.py") })
    inputs.files(
      fileTree(repositoryRoot.dir("ingest/src/main/resources")) {
        include("api/exchange-v1.openapi.json", "exchange/v1/schemas/*.json")
      },
    )
    outputs.upToDateWhen { false }
  }

val exchangeDocsChecks =
  listOf(
    exchangeDocsPython(
      "selftestExchangeDocsLinks",
      "Self-tests the exchange docs link checker.",
      listOf(".github/scripts/check_exchange_docs_links.py", "--selftest"),
    ),
    exchangeDocsPython(
      "checkExchangeDocsLinks",
      "Checks that every relative link of the exchange docs resolves and no German text is on them.",
      listOf(".github/scripts/check_exchange_docs_links.py"),
    ),
    exchangeDocsPython(
      "testExchangeDpopReference",
      "Runs the tests of the DPoP reference implementation in the exchange docs.",
      listOf("-m", "unittest", "discover", "-s", "docs/exchange/dpop-reference"),
    ),
    exchangeDocsPython(
      "selftestExchangeReference",
      "Self-tests the preparation of the exchange OpenAPI reference page.",
      listOf(".github/scripts/prepare_exchange_reference.py", "--selftest"),
    ),
    exchangeDocsPython(
      "selftestExchangeReferenceRender",
      "Self-tests the browser check of the exchange OpenAPI reference page.",
      listOf(".github/scripts/check_exchange_reference_render.py", "--selftest"),
    ),
    exchangeDocsPython(
      "prepareExchangeReference",
      "Prepares the exchange OpenAPI reference page into the build directory.",
      listOf(
        ".github/scripts/prepare_exchange_reference.py",
        "--out",
        layout.buildDirectory.dir("exchange-reference").get().asFile.absolutePath,
      ),
    ),
  )

tasks.register("checkExchangeDocs") {
  group = "verification"
  description =
    "Runs the checks of the Exchange Docs workflow's build job except the Jekyll build (links, German text, markdownlint, DPoP reference, OpenAPI reference)."
  dependsOn(exchangeDocsChecks, lintExchangeDocs)
}

tasks.named("check").configure {
  dependsOn("checkExchangeDocs")
  dependsOn(
    testMiniDomJs,
    testKrtPatchJs,
    testKrtFetchReadJs,
    testMaintenanceJs,
    testKrtFetchSwapPressJs,
    testLastWishJs,
    testKrtMapSymbolsJs,
    testLockHeldJs,
    testPageSectionsJs,
    testTrustedTypesJs,
    testClientErrorCspJs,
    testSafeUrl,
    testScrollCue,
    testTableSort,
    testCategoryFilterJs,
    testMaterialsMatrixJs,
    testReorderJs,
    testShortcutsJs,
    testNavRailJs,
    testNavSavedRefreshJs,
    testNavToggleNamesJs,
    testFavouriteOrderJs,
    testBoardSyncJs,
    testBankLiveSyncJs,
    testBankConfirmModalJs,
    testConfirmDialogJs,
    testDialogFocusJs,
    testMemberRolesJs,
    testHomeLocationJs,
    testOrdersMoneyBankJs,
    testOrdersMoneyPlayerBankJs,
    testOrdersMoneyAccountMovementJs,
    testOrdersMoneyCommitmentsJs,
    testOrdersMoneyShortfallJs,
    testOrderMoneyRecoveryJs,
    testSearchJs,
    testPaletteEntitySearchJs,
    testNumberFormatJs,
    testNumberInputSwapJs,
    testLocalisedNameJs,
    testRowFocusJs,
    testTabStripsJs,
    testTabStripPagesJs,
    testShipLoadoutsJs,
    testShipLoadoutDraftJs,
    testShipLoadoutHandsJs,
    testDialogPressesJs,
    testInventoryNoteModalJs,
    testShipLoadoutNotesJs,
    testShipLoadoutValuesJs,
    testLoadoutSharingJs,
    testSharedLoadoutJs,
    testOpenCodeJs,
    testLoadoutLinesJs,
    testHangarSquadronJs,
    testMissionDetailTabsJs,
    testMissionLoadoutsJs,
    testLoadoutWindowJs,
    testRefusedShipTypesJs,
    testMissionTemplateSourceJs,
    testNotificationBellLabelJs,
    testBlueprintStatsJs,
    testBlueprintWeaponModesJs,
    testBlueprintQualityRequestJs,
    testBlueprintEvidenceJs,
    testCatalogueAdminJs,
    testP4kJobPollJs,
    testP4kLostAnswerJs,
    testShipTypePickerJs,
    testListFilterJs,
    testLocationFilterJs,
    testHangarPageJs,
    testPersonalInventoryWritesJs,
    testRefineryOrdersFilterJs,
    testReputationUnitJs,
    testFlightAdjustJs,
    testFlightEditsJs,
    testFlightEndJs,
    testFlightEntryJs,
    testFlightFocusJs,
    testFlightLayerJs,
    testFlightListInViewJs,
    testFlightMapJs,
    testFlightNextJs,
    testFlightOnMapJs,
    testFlightOutageJs,
    testFlightPaceJs,
    testFlightRandomJs,
    testFlightSeenJs,
    testFlightStartJs,
    testFlightStoreJs,
    testFlightTakeOffJs,
    testFlightTicksJs,
    testFlightWriteBackJs,
    testFlightViewJs,
    testRouteAddStopJs,
    testRouteBuildJs,
    testRouteCandidatesJs,
    testRouteChangesJs,
    testRouteEditorJs,
    testRouteHistoryJs,
    testRouteJobJs,
    testRouteMarksJs,
    testRouteRatingsJs,
    testRouteWriteJs,
    testRouteRequestJs,
    testRouteResultJs,
    testRouteFactsJs,
    testRouteFormJs,
    testRoutePlannerJs,
    testRouteStoredPageJs,
    testMissionDetailHeadJs,
    testMissionFlightJs,
    testMissionFlightOnMapJs,
    testMissionRandomJs,
    testRouteLastPressJs,
    testRouteEditDialogsJs,
    testMissionRoutesPageJs,
    testMissionRouteRunsJs,
    testRouteListPagesJs,
    testMissionRoutesJs,
    testRouteMapsJs,
    testRouteOnMapJs,
    testRouteRatingsOnMapJs,
    testRouteSourceJs,
    testRouteSourcesOnMapJs,
    testRouteAddressJs,
    testRouteStopsJs,
    testStarmapDataJs,
    testStarmapExtensionsJs,
    testStarmapFilterJs,
    testStarmapFocusJs,
    testStarmapGlobeJs,
    testStarmapLiveJs,
    testStarmapMenuJs,
    testStarmapMovesJs,
    testStarmapNamesJs,
    testStarmapPageJs,
    testStarmapSceneJs,
    testStarmapSearchJs,
    testStarmapShopsJs,
    testStarmapSmallMapJs,
    testStarmapStockJs,
    testStarmapSurfaceJs,
    testStarmapStepsJs,
    testStarmapMeasureJs,
    testStarmapRegionJs,
    testStarmapWaysJs,
    testStarmapTextsJs,
    testStarmapGoodFieldJs,
    testSearchableSelectJs,
    testOrderCollectionLiveJs,
    testLoanerMatrixJs,
    testLoanerPairsJs,
    testLoanerTextsJs,
    testTradeRouteAdminJs,
    testShipDataConceptJs,
    testShipDataLiveSyncJs,
    testHiddenLoanersJs,
    testUndoLeftOutJs,
    testUndoOutcomeJs,
    testConnectedAppsConfirmJs,
    testOwnerPickerJs,
    testOrdersDetailInventoryJs,
    testOrdersDetailProductionJs,
    testOrgUnitContextSyncJs,
    testEslintBans,
    checkVendoredThree,
    testVendorThreeJs,
    testPageCapabilitiesJs,
    testTypecheckRatchet,
    lintCss,
    lintCssInline,
    lintProbeJs,
    lintHtml,
    testLintHtml,
    lintJs,
    prettierCheck,
    typecheckJs,
    testGenApiTypes,
    testLiveSyncJs,
    testDashboardWidgetsJs,
    testUnsavedChangesJs,
    testDraftsJs,
    testOrderItemDraftsJs,
    testMissionCreateDraftJs,
    testMissionTemplateDraftJs,
    testMissionTemplatesJs,
    testMissionPlanningRowsDraftJs,
    testRefineryEditDraftJs,
  )
}
