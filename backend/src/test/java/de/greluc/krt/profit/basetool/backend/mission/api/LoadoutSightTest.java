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

package de.greluc.krt.profit.basetool.backend.mission.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Who sees the loadout of a ship a plan holds (REQ-LOADOUT-033, REQ-TRADE-104). */
class LoadoutSightTest {

  private static final UUID SHIP = UUID.randomUUID();

  @ParameterizedTest
  @CsvSource({
    "EVERY,true,true,true,true",
    "MISSION,true,false,false,false",
    "OWN,false,false,false,false"
  })
  void anothersShipShowsAsFarAsTheReaderReaches(
      LoadoutReach reach, boolean carried, boolean offRoster, boolean swapped, boolean gone) {
    LoadoutSight sight = new LoadoutSight(reach, Set.of(UUID.randomUUID()));

    assertThat(sight.shows(SHIP, unit(SHIP, true))).isEqualTo(carried);
    assertThat(sight.shows(SHIP, unit(SHIP, false))).isEqualTo(offRoster);
    assertThat(sight.shows(SHIP, unit(UUID.randomUUID(), true))).isEqualTo(swapped);
    assertThat(sight.shows(SHIP, null)).isEqualTo(gone);
  }

  @ParameterizedTest
  @EnumSource
  void theirOwnShipShowsWhateverBecameOfTheUnit(LoadoutReach reach) {
    LoadoutSight sight = new LoadoutSight(reach, Set.of(SHIP));

    assertThat(sight.shows(SHIP, unit(SHIP, false))).isTrue();
    assertThat(sight.shows(SHIP, unit(UUID.randomUUID(), true))).isTrue();
    assertThat(sight.shows(SHIP, null)).isTrue();
  }

  @Test
  void aShipTypeHasNothingToHide() {
    assertThat(new LoadoutSight(LoadoutReach.OWN, Set.of()).shows(null, null)).isTrue();
  }

  private static RouteUnit unit(UUID hangarShip, boolean ownerOnRoster) {
    return new RouteUnit(
        UUID.randomUUID(), "Alpha", UUID.randomUUID(), hangarShip, null, ownerOnRoster, false);
  }
}
