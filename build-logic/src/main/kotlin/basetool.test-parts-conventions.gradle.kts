import org.gradle.testing.jacoco.plugins.JacocoTaskExtension

plugins { id("basetool.coverage-conventions") }

val partsProperty = "${project.name}TestParts"
val partCount =
  providers.gradleProperty(partsProperty).orNull?.let { value ->
    value.toIntOrNull()?.takeIf { it >= 2 }
      ?: throw GradleException("-P$partsProperty is a whole number from 2 on, got '$value'.")
  }

if (partCount != null) {
  val suite = sourceSets["test"]

  val inventory =
    tasks.register<Test>("testInventory") {
      group = LifecycleBasePlugin.VERIFICATION_GROUP
      description = "Lists every test class of the suite without running a test (REQ-OPS-074)."
      testClassesDirs = suite.output.classesDirs
      classpath = suite.runtimeClasspath
      dryRun = true
      extensions.configure<JacocoTaskExtension> { isEnabled = false }
    }

  val parts =
    (1..partCount).map { index ->
      tasks.register<Test>("testPart$index") {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Runs part $index of $partCount of the test suite (REQ-OPS-074)."
        testClassesDirs = suite.output.classesDirs
        classpath = suite.runtimeClasspath
        systemProperty("basetool.test.shard", "$index/$partCount")
      }
    }

  // Two of them at once would start twice the test JVMs `maxParallelForks` allows. Each names all
  // earlier ones, because an excluded task passes no order on.
  val inOrder = listOf(inventory) + parts
  inOrder.forEachIndexed { index, task ->
    task.configure { mustRunAfter(inOrder.take(index)) }
  }

  tasks.named<Test>("test") {
    testClassesDirs = files()
    classpath = files()
    dependsOn(parts)
  }

  val partData = parts.map { part ->
    part.map { it.extensions.getByType<JacocoTaskExtension>().destinationFile!! }
  }
  tasks.named<JacocoReport>("jacocoTestReport") { executionData.from(partData) }
  tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    executionData.from(partData)
  }
}
