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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.RepositoryRoot;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/**
 * A link write answers before the frontend gives up on the request: its wait for the lock takes at
 * most half of each limit the frontend puts on a backend call, which leaves the other half to the
 * write itself (REQ-P4K-117).
 */
class StarmapLinkWaitBoundTest {

  private static final String FRONTEND_CONFIG = "frontend/src/main/resources/application.yml";

  @ParameterizedTest
  @ValueSource(
      strings = {
        "app.http.read-timeout",
        "app.http.response-timeout",
        "resilience4j.timelimiter.configs.default.timeoutDuration"
      })
  void theWaitForTheLock_leavesHalfOfTheFrontendsLimitToTheWrite(String limit) throws IOException {
    assertThat(StarmapAdminService.LOCK_WAIT.multipliedBy(2))
        .as("twice the wait for the lock against the frontend's %s", limit)
        .isLessThanOrEqualTo(frontendLimit(limit));
  }

  private static @NotNull Duration frontendLimit(@NotNull String key) throws IOException {
    List<PropertySource<?>> sources =
        new YamlPropertySourceLoader()
            .load(
                "frontend", new FileSystemResource(RepositoryRoot.find().resolve(FRONTEND_CONFIG)));
    return sources.stream()
        .map(source -> source.getProperty(key))
        .filter(value -> value != null)
        .map(value -> DurationStyle.detectAndParse(value.toString()))
        .findFirst()
        .orElseThrow(() -> new AssertionError(key + " is missing in " + FRONTEND_CONFIG));
  }
}
