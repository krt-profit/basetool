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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Who sees the loadout of a ship a plan holds (REQ-LOADOUT-033, REQ-TRADE-104). */
class LoadoutSightTest {

  private static final UUID SHIP = UUID.randomUUID();

  @ParameterizedTest
  @CsvSource({"EVERY,true,true,true", "MISSION,true,false,false", "OWN,false,false,false"})
  void anothersShipShowsAsFarAsTheReaderReaches(
      LoadoutReach reach, boolean flown, boolean swapped, boolean noneFlown) {
    LoadoutSight sight = new LoadoutSight(reach, Set.of(UUID.randomUUID()));

    assertThat(sight.shows(SHIP, SHIP)).isEqualTo(flown);
    assertThat(sight.shows(SHIP, UUID.randomUUID())).isEqualTo(swapped);
    assertThat(sight.shows(SHIP, null)).isEqualTo(noneFlown);
  }

  @ParameterizedTest
  @EnumSource
  void theirOwnShipShowsWhateverBecameOfTheUnit(LoadoutReach reach) {
    LoadoutSight sight = new LoadoutSight(reach, Set.of(SHIP));

    assertThat(sight.shows(SHIP, UUID.randomUUID())).isTrue();
    assertThat(sight.shows(SHIP, null)).isTrue();
  }

  @ParameterizedTest
  @EnumSource
  void aShipThatLeftTheHangarShowsOnlyToWhoSeesEveryLoadout(LoadoutReach reach) {
    LoadoutSight sight = new LoadoutSight(reach, Set.of(SHIP));

    assertThat(sight.shows(null, null)).isEqualTo(reach == LoadoutReach.EVERY);
    assertThat(sight.shows(null, SHIP)).isEqualTo(reach == LoadoutReach.EVERY);
  }
}
