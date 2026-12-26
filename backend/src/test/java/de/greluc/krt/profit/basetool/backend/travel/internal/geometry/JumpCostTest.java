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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.JumpPace;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Which of two ways is the better one: least time, then distance, then jumps (REQ-TRADE-012). */
class JumpCostTest {

  private static final TravelTimes TIMES = new TravelTimes(10, 300);
  private static final JumpPace BEACON = TIMES.paceOf(TestDrives.BEACON);
  private static final JumpPace TS_2 = TIMES.paceOf(TestDrives.TS_2);

  @Test
  @DisplayName("without a ship the distance decides, then the jumps")
  void withoutAShipTheDistanceDecides() {
    JumpCost direct = cost(List.of(), 4);
    JumpCost inTwo = cost(List.of(), 1, 3);
    JumpCost shorter = cost(List.of(), 1, 2);

    isBetter(shorter, direct);
    isBetter(direct, inTwo);
    assertThat(direct.isNowhereWorseThan(cost(List.of(), 4))).isTrue();
  }

  @Test
  @DisplayName("with a ship the time decides, whatever the distance")
  void withAShipTheTimeDecides() {
    isBetter(cost(List.of(BEACON), 4e6), cost(List.of(BEACON), 1e6, 2e6));
  }

  @Test
  @DisplayName(
      "of equally fast ways the shorter one is better, of equally long ones that with fewer jumps")
  void theDistanceBreaksATie() {
    JumpPace pace = mock(JumpPace.class);
    when(pace.furtherJumpSeconds(anyDouble()))
        .thenAnswer(jump -> jump.<Double>getArgument(0) > 2 ? 20.0 : 10.0);
    List<JumpPace> ship = List.of(pace);

    isBetter(cost(ship, 2, 2), cost(ship, 5));
    isBetter(cost(ship, 4), cost(ship, 2, 2));
  }

  @Test
  @DisplayName("a way only one ship of a convoy is faster on beats none")
  void aConvoyKeepsBothWays() {
    List<JumpPace> convoy = List.of(BEACON, TS_2);
    JumpCost oneLongJump = cost(convoy, 60e9);
    JumpCost twoShortJumps = cost(convoy, 20e9, 20e9);

    assertThat(oneLongJump.isNowhereWorseThan(twoShortJumps)).isFalse();
    assertThat(twoShortJumps.isNowhereWorseThan(oneLongJump)).isFalse();
    assertThat(JumpCost.CHEAPEST_FIRST.compare(twoShortJumps, oneLongJump)).isNegative();
  }

  private static void isBetter(JumpCost better, JumpCost worse) {
    assertThat(better.isNowhereWorseThan(worse)).isTrue();
    assertThat(worse.isNowhereWorseThan(better)).isFalse();
    assertThat(JumpCost.CHEAPEST_FIRST.compare(better, worse)).isNegative();
  }

  private static JumpCost cost(List<JumpPace> ships, double... jumps) {
    JumpCost cost = JumpCost.ofStart(ships);
    for (double metres : jumps) {
      cost = cost.afterJump(metres, ships);
    }
    return cost;
  }
}
