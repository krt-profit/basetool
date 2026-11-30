import app.cash.licensee.UnusedAction
import de.greluc.krt.profit.basetool.conventions.OssLicensePolicy
import de.greluc.krt.profit.basetool.conventions.ShippedLicenseReport

plugins {
  id("basetool.java-conventions")
  id("app.cash.licensee")
}

licensee {
  OssLicensePolicy.allowedLicenses.forEach { allow(it) }
  OssLicensePolicy.urlAliases
    .filterValues { it in OssLicensePolicy.allowedLicenses }
    .forEach { (url, spdxId) -> allowUrl(url) { because("the linked text is $spdxId") } }
  OssLicensePolicy.coordinateOverrides.forEach { (coordinate, versionAndId) ->
    val (group, artifact) = coordinate.split(':')
    allowDependency(group, artifact, versionAndId.first) {
      because("POM names no usable licence; the jar's LICENSE.txt is ${versionAndId.second}")
    }
  }
  unusedAction(UnusedAction.IGNORE)
}

val licenseeTask = tasks.named<app.cash.licensee.LicenseeTask>("licensee")

val shippedLicenseReport =
  tasks.register<ShippedLicenseReport>("shippedLicenseReport") {
    description = "Narrows this module's Licensee report to the libraries its deliverable packs."
    licenseeReport.set(licenseeTask.flatMap { it.jsonOutput })
    module.set(project.name)
    report.set(layout.buildDirectory.file("oss-license-report/${project.name}.json"))
    packedFrom(configurations.named("runtimeClasspath"), emptySet())
  }

pluginManager.withPlugin("org.springframework.boot") {
  shippedLicenseReport.configure {
    packedFrom(
      configurations.named("productionRuntimeClasspath"),
      ShippedLicenseReport.BOOT_UNPACKED_JAR_TYPES,
    )
  }
}

configurations.consumable("ossLicenseReportElements") {
  attributes { attribute(Usage.USAGE_ATTRIBUTE, objects.named("oss-license-report")) }
  outgoing.artifact(shippedLicenseReport.flatMap { it.report })
}
