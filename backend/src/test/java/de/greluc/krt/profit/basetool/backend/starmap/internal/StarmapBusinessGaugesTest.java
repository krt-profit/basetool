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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import static de.greluc.krt.profit.basetool.backend.starmap.internal.MapObjectFixture.SYSTEM;
import static de.greluc.krt.profit.basetool.backend.starmap.internal.MapObjectFixture.object;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The map objects by kind that the monitoring reads (REQ-MAP-036). */
class StarmapBusinessGaugesTest {

  private static final UUID OTHER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c2");

  private final List<MapObjectFacts> objects = new ArrayList<>();
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private Instant now = Instant.parse("2955-01-01T00:00:00Z");
  private boolean down;

  private final StarmapBusinessGauges gauges =
      new StarmapBusinessGauges(
          new StarmapService(
              () -> {
                if (down) {
                  throw new IllegalStateException("down");
                }
                return new MapCatalogueFacts(
                    List.of(
                        new MapSystemFacts(SYSTEM, "Stanton", true),
                        new MapSystemFacts(OTHER, "Pyro", true)),
                    List.copyOf(objects));
              },
              () -> new SystemGraph(List.of()),
              new StarmapProperties(
                  new StarmapProperties.Grouping(100_000),
                  new StarmapProperties.Measure(10, 60),
                  new StarmapProperties.Shops(30),
                  new StarmapProperties.Filter(120)),
              JsonMapper.builder().build()),
          ((InstantSource) () -> now).withZone(ZoneOffset.UTC));

  @BeforeEach
  void register() {
    gauges.register(registry);
  }

  @Test
  @DisplayName("every kind is counted over all star systems, a kind without objects as zero")
  void everyKindIsCounted() {
    objects.add(object("Planet", "Hurston").facts());
    objects.add(object("Planet", "Pyro I").withSystemId(OTHER).facts());
    objects.add(object("LandingZone", "Lorville").withNavIcon("LandingZone").facts());

    gauges.sample();

    assertThat(count(MapObjectKind.CELESTIAL_BODY)).isEqualTo(2);
    assertThat(count(MapObjectKind.LANDING_ZONE)).isEqualTo(1);
    assertThat(count(MapObjectKind.OUTPOST)).isZero();
    assertThat(registry.find(StarmapMetricNames.OBJECTS).gauges())
        .hasSize(MapObjectKind.values().length);
  }

  @Test
  @DisplayName("the counts hold for a while and then follow the map")
  void theCountsFollowTheMap() {
    objects.add(object("Planet", "Hurston").facts());
    gauges.sample();
    objects.clear();

    now = now.plus(StarmapBusinessGauges.RECOUNT_AFTER).minusSeconds(1);
    gauges.sample();
    assertThat(count(MapObjectKind.CELESTIAL_BODY)).isEqualTo(1);

    now = now.plusSeconds(1);
    gauges.sample();
    assertThat(count(MapObjectKind.CELESTIAL_BODY)).isZero();
  }

  @Test
  @DisplayName("a count that failed is taken again at the next sample")
  void aFailedCountIsTakenAgain() {
    objects.add(object("Planet", "Hurston").facts());
    down = true;
    assertThatThrownBy(gauges::sample).isInstanceOf(IllegalStateException.class);

    down = false;
    gauges.sample();

    assertThat(count(MapObjectKind.CELESTIAL_BODY)).isEqualTo(1);
  }

  private double count(MapObjectKind kind) {
    return registry.get(StarmapMetricNames.OBJECTS).tag("kind", kind.name()).gauge().value();
  }
}
