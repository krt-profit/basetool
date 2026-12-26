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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The nine kinds of map objects and what shows at first (REQ-MAP-010). */
class MapObjectKindTest {

  @ParameterizedTest
  @CsvSource({
    "Star,,NONE,CELESTIAL_BODY",
    "Planet,,NONE,CELESTIAL_BODY",
    "Moon,,NONE,CELESTIAL_BODY",
    "Manmade,LandingZone,NONE,LANDING_ZONE",
    "LandingZone,LandingZone,NONE,LANDING_ZONE",
    "LandingZone,Default,NONE,SPECIAL_SITE",
    "JumpPoint,Station,GATEWAY,GATEWAY",
    "JumpPoint,Station,NONE,STATION",
    "Manmade_VisibleOutsideRange,,GATEWAY,GATEWAY",
    "Manmade,Station,GATEWAY,GATEWAY",
    "Manmade,Station,NONE,STATION",
    "Manmade,,STATION,STATION",
    "Outpost,,STATION,STATION",
    "Outpost,Outpost,NONE,OUTPOST",
    "Outpost,Default,NONE,OUTPOST",
    "Outpost,,NONE,OUTPOST",
    "Outpost_InvalidQT,,NONE,OUTPOST",
    "LagrangePoint,,NONE,LAGRANGE_POINT",
    "AsteroidBase,,NONE,ASTEROID_BASE",
    "Manmade,,NONE,INSTALLATION",
    "Manmade_VisibleOutsideRange,,NONE,INSTALLATION",
    "PointOfInterest,,NONE,SPECIAL_SITE",
    "NavPoint,,NONE,SPECIAL_SITE",
    ",,NONE,SPECIAL_SITE"
  })
  @DisplayName("the first rule that matches gives the kind")
  void theFirstMatchingRuleDecides(
      String type, String navIcon, MapStationLink station, MapObjectKind kind) {
    assertThat(
            MapObjectKind.of(
                object(type, "Fixture").withNavIcon(navIcon).withStation(station).facts()))
        .isEqualTo(kind);
  }

  @ParameterizedTest
  @CsvSource({
    "Planet,true",
    "Outpost,true",
    "LagrangePoint,true",
    "AsteroidBase,false",
    "Manmade,false",
    "PointOfInterest,false"
  })
  @DisplayName("asteroid bases, installations and special sites start switched off")
  void threeKindsStartSwitchedOff(String type, boolean shown) {
    var facts = object(type, "Fixture").facts();

    assertThat(MapObjectKind.of(facts).showsAtFirst(facts)).isEqualTo(shown);
  }

  @Test
  @DisplayName("a link or a storage place shows an object whose kind starts switched off")
  void aLinkOrStoragePlaceShowsAtFirst() {
    var linked = object("AsteroidBase", "Linked").linked().facts();
    var stored = object("AsteroidBase", "Stored").withStoragePlace("Lager").facts();

    assertThat(MapObjectKind.ASTEROID_BASE.showsAtFirst(linked)).isTrue();
    assertThat(MapObjectKind.ASTEROID_BASE.showsAtFirst(stored)).isTrue();
  }
}
