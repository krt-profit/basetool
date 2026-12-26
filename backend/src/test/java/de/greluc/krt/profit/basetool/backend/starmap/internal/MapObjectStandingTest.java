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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Which objects the starmap draws, which it only lists, and why (REQ-MAP-009). */
class MapObjectStandingTest {

  private static final MapObjectFixture PLACE = object("Outpost", "Fixture");

  @Test
  @DisplayName("a visible object is drawn without a mark")
  void aVisibleObjectIsDrawn() {
    assertThat(standing(PLACE)).isEqualTo(new MapObjectStanding(true, null));
  }

  @Test
  @DisplayName("an object the game hides is drawn once it carries a storage place")
  void aHiddenObjectIsDrawnWithAStoragePlace() {
    MapObjectFixture hidden = PLACE.withVisibility(MapObjectVisibility.HIDDEN_BY_RULE);

    assertThat(standing(hidden)).isNull();
    assertThat(standing(hidden.linked())).isNull();
    assertThat(standing(hidden.withStoragePlace("Lager")))
        .isEqualTo(new MapObjectStanding(true, MapObjectMark.HIDDEN_IN_GAME));
  }

  @Test
  @DisplayName("a storage place an admin hid is listed and not drawn")
  void aStoragePlaceAnAdminHidIsListed() {
    MapObjectFixture hidden = PLACE.withVisibility(MapObjectVisibility.HIDDEN_BY_ADMIN).linked();

    assertThat(standing(hidden)).isNull();
    assertThat(standing(hidden.withStoragePlace("Lager")))
        .isEqualTo(new MapObjectStanding(false, MapObjectMark.HIDDEN_BY_ADMIN));
  }

  @Test
  @DisplayName("a storage place the last import no longer has is listed, any other object is gone")
  void aVanishedStoragePlaceIsListed() {
    MapObjectFixture gone = PLACE.withVisibility(MapObjectVisibility.RETIRED).linked();

    assertThat(standing(gone)).isNull();
    assertThat(standing(gone.withStoragePlace("Lager").withPosition(null)))
        .isEqualTo(new MapObjectStanding(false, MapObjectMark.NOT_IN_GAME));
  }

  @ParameterizedTest
  @EnumSource(names = {"VISIBLE", "HIDDEN_BY_RULE"})
  @DisplayName("an object without a position is listed only with a link or a storage place")
  void anObjectWithoutAPositionIsListedWithALink(MapObjectVisibility visibility) {
    MapObjectFixture unplaced = PLACE.withPosition(null).withVisibility(visibility);
    MapObjectStanding listed = new MapObjectStanding(false, MapObjectMark.POSITION_UNKNOWN);

    assertThat(standing(unplaced)).isNull();
    assertThat(standing(unplaced.linked())).isEqualTo(listed);
    assertThat(standing(unplaced.withStoragePlace("Lager"))).isEqualTo(listed);
  }

  @Test
  @DisplayName("an object in no known star system appears nowhere, a storage place included")
  void anObjectWithoutASystemAppearsNowhere() {
    assertThat(standing(PLACE.withSystemId(null).withStoragePlace("Lager"))).isNull();
  }

  private static MapObjectStanding standing(MapObjectFixture object) {
    return MapObjectStanding.of(object.facts().presence());
  }
}
