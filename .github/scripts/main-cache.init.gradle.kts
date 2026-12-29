/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

/** Serializes cache build tasks even when Gradle restores an isolated task graph. */
abstract class MainCacheSlot : BuildService<BuildServiceParameters.None>

gradle.lifecycle.beforeProject {
  val slot =
    gradle.sharedServices.registerIfAbsent("mainCacheSlot", MainCacheSlot::class.java) {
      maxParallelUsages.set(1)
    }
  tasks.configureEach { usesService(slot) }
}
