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

import static de.greluc.krt.profit.basetool.backend.starmap.internal.MapObjectFixture.object;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The body each object of a star system belongs to (REQ-MAP-011). */
class BodyGroupsTest {

  private static final double REACH = 100_000_000;

  private static final MapObjectFacts PLANET = object("Planet", "Planet").at(1_000_000).facts();
  private static final MapObjectFacts FAR_PLANET = object("Planet", "Far").at(9_000_000).facts();
  private static final MapObjectFacts MOON = object("Moon", "Moon").at(1_400_000).facts();

  private final BodyGroups groups =
      new BodyGroups(List.of(object("Star", "Star").facts(), PLANET, FAR_PLANET, MOON), REACH);

  @Test
  @DisplayName("a place belongs to a body 99,000 km away and stands free 101,000 km from it")
  void aPlaceBelongsToABodyWithinReach() {
    assertThat(bodyOf(object("Outpost", "Near").at(1_499_000))).isEqualTo(MOON.id());
    assertThat(bodyOf(object("Outpost", "Edge").at(1_500_000))).isEqualTo(MOON.id());
    assertThat(bodyOf(object("Outpost", "Free").at(1_501_000))).isNull();
  }

  @Test
  @DisplayName("the nearest of two bodies within reach wins")
  void theNearestBodyWins() {
    MapObjectFacts closeMoon = object("Moon", "Close").at(1_050_000).facts();
    BodyGroups crowded = new BodyGroups(List.of(PLANET, closeMoon), REACH);
    MapObjectFacts place = object("Manmade", "Place").at(1_020_000).facts();
    MapObjectFacts beyond = object("Manmade", "Beyond").at(1_030_000).facts();

    assertThat(crowded.bodyOf(place, MapObjectKind.STATION)).isEqualTo(PLANET.id());
    assertThat(crowded.bodyOf(beyond, MapObjectKind.STATION)).isEqualTo(closeMoon.id());
  }

  @Test
  @DisplayName("a place near the star only stands free")
  void theStarHoldsNoPlaces() {
    assertThat(bodyOf(object("Manmade", "Solar").at(10))).isNull();
  }

  @Test
  @DisplayName("a moon belongs to the nearest planet, however far; planet and star stand free")
  void aMoonBelongsToTheNearestPlanet() {
    assertThat(groups.bodyOf(MOON, MapObjectKind.CELESTIAL_BODY)).isEqualTo(PLANET.id());
    assertThat(groups.bodyOf(PLANET, MapObjectKind.CELESTIAL_BODY)).isNull();
    assertThat(bodyOf(object("Star", "Star"))).isNull();
  }

  @Test
  @DisplayName("a Lagrange point and an object without a position stand free")
  void aLagrangePointStandsFree() {
    assertThat(bodyOf(object("LagrangePoint", "L1").at(1_000_010))).isNull();
    assertThat(bodyOf(object("Outpost", "Unplaced").withPosition(null))).isNull();
  }

  private UUID bodyOf(MapObjectFixture object) {
    MapObjectFacts facts = object.facts();
    return groups.bodyOf(facts, MapObjectKind.of(facts));
  }
}
