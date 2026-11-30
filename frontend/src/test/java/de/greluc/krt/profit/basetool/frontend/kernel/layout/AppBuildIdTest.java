/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.frontend.kernel.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Properties;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;

/**
 * Unit tests for {@link AppBuildId} (REQ-FE-042): the identifier tells two builds apart, stays the
 * same for one build, never contains the version, and falls back to {@code dev} without build info.
 */
class AppBuildIdTest {

  private static final String TIME = "2026-11-30T09:18:52.217058900Z";

  @Test
  void oneBuildAlwaysYieldsTheSameOpaqueIdentifier() {
    String id = AppBuildId.of(build("1.27.3", TIME));

    assertEquals(id, AppBuildId.of(build("1.27.3", TIME)));
    assertTrue(id.matches("[0-9a-f]{16}"), "16 hex digits, so no version can show: " + id);
  }

  @Test
  void anotherVersionOrAnotherBuildTimeYieldsAnotherIdentifier() {
    String id = AppBuildId.of(build("1.27.3", TIME));

    assertNotEquals(id, AppBuildId.of(build("1.27.4", TIME)));
    assertNotEquals(id, AppBuildId.of(build("1.27.3", "2026-11-30T09:18:53Z")));
  }

  @Test
  void withoutBuildInfoTheIdentifierIsTheDevFallback() {
    assertEquals(AppBuildId.FALLBACK_ID, AppBuildId.of(null));
    assertEquals(AppBuildId.FALLBACK_ID, AppBuildId.of(new BuildProperties(new Properties())));
  }

  @Test
  void aBlankVersionWithABuildTimeStillYieldsAnIdentifier() {
    assertTrue(AppBuildId.of(build("  ", TIME)).matches("[0-9a-f]{16}"));
  }

  private static @NotNull BuildProperties build(@NotNull String version, @NotNull String time) {
    Properties props = new Properties();
    props.setProperty("version", version);
    props.setProperty("time", time);
    return new BuildProperties(props);
  }
}
