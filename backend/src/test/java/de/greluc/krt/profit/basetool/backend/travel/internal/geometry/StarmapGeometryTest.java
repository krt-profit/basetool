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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.STANTON;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelObjectKind;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What the geometry takes from the starmap objects (REQ-TRADE-043). */
class StarmapGeometryTest {

  @Test
  @DisplayName("obstacles and waypoints are kept per star system")
  void obstaclesAndWaypointsAreKeptPerSystem() {
    StarmapGeometry geometry =
        geometry(
            new TravelFactsBuilder().planet("hurston", 10, 3.0).station("everus", 14, 1).build());

    assertThat(geometry.systemOf(STANTON))
        .isEqualTo(
            new SystemSpace(
                List.of(new Sphere(id("hurston"), new StarmapPosition(10, 0, 0), 3)),
                List.of(new Waypoint(id("everus"), new StarmapPosition(14, 1, 0)))));
    assertThat(geometry.systemOf(id("pyro"))).isEqualTo(SystemSpace.EMPTY);
  }

  @Test
  @DisplayName("a body without a radius and one with a zero radius obstruct nothing")
  void aBodyWithoutARadiusObstructsNothing() {
    StarmapGeometry geometry =
        geometry(
            new TravelFactsBuilder().planet("unknown", 1, null).planet("zero", 2, 0.0).build());

    assertThat(geometry.systemOf(STANTON).obstacles()).isEmpty();
  }

  @Test
  @DisplayName("an object without a position or a system is neither obstacle nor waypoint")
  void anUnplacedObjectIsNeitherObstacleNorWaypoint() {
    StarmapGeometry geometry =
        geometry(
            new TravelFactsBuilder()
                .object(planet("delamar", STANTON, null))
                .object(planet("nowhere", null, new StarmapPosition(1, 2, 3)))
                .build());

    assertThat(geometry.systemOf(STANTON)).isEqualTo(SystemSpace.EMPTY);
  }

  @Test
  @DisplayName("a body is near a placed object, never near another body or by a stand-in position")
  void onlyAPlacedObjectHasABodyNear() {
    StarmapGeometry geometry =
        StarmapGeometry.of(
            new TravelFactsBuilder()
                .moon("rock", new StarmapPosition(0, 0, 0), 1.0, 1.0)
                .station("orbiter", 10, 0)
                .unplaced("depot", null, "rock")
                .build(),
            new TravelTimes(10, 300));

    assertThat(geometry.bodyNear(id("orbiter"), 10)).isEqualTo(id("rock"));
    assertThat(geometry.bodyNear(id("depot"), 10)).isNull();
    assertThat(geometry.bodyNear(id("rock"), 10)).isNull();
  }

  @Test
  @DisplayName("equal data has the same version and moved data another")
  void theVersionFollowsTheData() {
    String version = geometry(new TravelFactsBuilder().planet("a", 1, 1.0).build()).version();

    assertThat(geometry(new TravelFactsBuilder().planet("a", 1, 1.0).build()).version())
        .isEqualTo(version);
    assertThat(geometry(new TravelFactsBuilder().planet("a", 2, 1.0).build()).version())
        .isNotEqualTo(version);
  }

  @Test
  @DisplayName("other settings of the time model give another version")
  void theVersionFollowsTheSettings() {
    TravelCatalogueFacts facts = new TravelFactsBuilder().planet("a", 1, 1.0).build();

    assertThat(StarmapGeometry.of(facts, new TravelTimes(10, 300)).version())
        .isNotEqualTo(StarmapGeometry.of(facts, new TravelTimes(11, 300)).version())
        .isNotEqualTo(StarmapGeometry.of(facts, new TravelTimes(10, 301)).version());
  }

  private static StarmapGeometry geometry(TravelCatalogueFacts facts) {
    return StarmapGeometry.of(facts, new TravelTimes(10, 300));
  }

  private static TravelObjectFacts planet(String name, UUID system, StarmapPosition position) {
    return new TravelObjectFacts(
        id(name),
        null,
        TravelObjectKind.PLANET,
        system,
        null,
        List.of(),
        List.of(),
        position,
        5.0,
        6.0,
        null,
        true,
        true,
        null);
  }
}
