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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.platform.internal.JacksonConfig;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/** What a job stores of its routes, with the application's own mapper. */
class StoredRouteTest {

  private static final int ROUTES = 5;

  /** The size the sizing of the shared Redis counts with (REQ-OPS-018). */
  private static final int MOST_BYTES = 128 * 1024;

  private final RandomRoutes routes = new RandomRoutes();

  @Test
  void aFullRouteSurvivesTheStoreAndKeepsToTheSizeTheRedisIsSizedFor() {
    TradeRouteResult result =
        TradeRouteResult.ofRoutes(
            "2954-06-15T12:00:00Z/4711",
            Instant.parse("2954-06-15T12:00:00Z"),
            Stream.generate(routes::route).limit(ROUTES).toList());

    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
        .withUserConfiguration(JacksonConfig.class)
        .run(context -> {
          JsonMapper json = context.getBean(JsonMapper.class);
          String stored = CompactJson.write(json, result);

          assertThat(CompactJson.read(json, stored, TradeRouteResult.class)).contains(result);
          assertThat(stored.getBytes(StandardCharsets.UTF_8)).hasSizeLessThan(MOST_BYTES);
        });
  }
}
