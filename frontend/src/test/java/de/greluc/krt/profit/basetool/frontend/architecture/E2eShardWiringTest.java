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

package de.greluc.krt.profit.basetool.frontend.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.testsupport.shard.TestShardFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Verifies that {@code -Pe2e.shard} reaches the {@link TestShardFilter} of the E2E suite
 * (REQ-OPS-066), reading the build script and the service registration as text; without that link
 * every shard runs the whole suite.
 */
class E2eShardWiringTest {

  /** The frontend build script, relative to the {@code frontend} module the test runs in. */
  private static final Path BUILD_SCRIPT = Path.of("build.gradle.kts");

  /** The registration that turns the filter on for the e2e source set. */
  private static final Path REGISTRATION =
      Path.of(
          "src/e2e/resources/META-INF/services/org.junit.platform.launcher.PostDiscoveryFilter");

  /**
   * {@code e2eTest} hands {@code -Pe2e.shard} to the JVM under the system property the filter
   * reads.
   *
   * @throws IOException if the build script cannot be read
   */
  @Test
  void e2eTestPassesTheShardUnderTheFiltersProperty() throws IOException {
    assertThat(Files.readString(BUILD_SCRIPT, StandardCharsets.UTF_8))
        .as("e2eTest must set the system property TestShardFilter reads from -Pe2e.shard")
        .contains(
            "(findProperty(\"e2e.shard\") as String?)?.let { systemProperty(\""
                + TestShardFilter.PROPERTY
                + "\", it) }");
  }

  /**
   * The e2e source set registers exactly the shard filter as a post-discovery filter.
   *
   * @throws IOException if the registration cannot be read
   */
  @Test
  void theE2eSourceSetRegistersTheShardFilter() throws IOException {
    assertThat(Files.readAllLines(REGISTRATION, StandardCharsets.UTF_8))
        .as("the e2e source set must register TestShardFilter with the JUnit launcher")
        .containsExactly(TestShardFilter.class.getName());
  }
}
