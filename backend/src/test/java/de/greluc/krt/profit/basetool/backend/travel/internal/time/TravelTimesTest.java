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

package de.greluc.krt.profit.basetool.backend.travel.internal.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The overheads of a leg's jumps (REQ-TRADE-011). */
class TravelTimesTest {

  /** Covers 1000 m in 20 s. */
  private static final QuantumDrive DRIVE = new QuantumDrive(100, 50, 10, 10, 4, 12);

  private static final PathSection JUMP = new PathSection.Jump(1_000);

  private static final PathSection TUNNEL =
      new PathSection.Crossing(TravelFactsBuilder.connection("stanton", "pyro"));

  private final TravelTimes times = new TravelTimes(10, 300);

  @Test
  @DisplayName("the first jump adds spooling and alignment")
  void theFirstJumpSpoolsAndAligns() {
    assertThat(times.seconds(List.of(JUMP), DRIVE)).isCloseTo(34, within(1e-9));
  }

  @Test
  @DisplayName("a further jump adds the longer of cooldown and spooling, and alignment")
  void aFurtherJumpCoolsDownAndAligns() {
    assertThat(times.seconds(List.of(JUMP, JUMP), DRIVE)).isCloseTo(34 + 42, within(1e-9));
    assertThat(times.seconds(List.of(JUMP, JUMP), new QuantumDrive(100, 50, 10, 10, 12, 4)))
        .isCloseTo(42 + 42, within(1e-9));
  }

  @Test
  @DisplayName("the way over a surface is timed like one jump of its length")
  void anArcIsTimedLikeAJump() {
    assertThat(times.seconds(List.of(new PathSection.Arc(1_000)), DRIVE))
        .isCloseTo(34, within(1e-9));
  }

  @Test
  @DisplayName("a tunnel costs its constant and is no jump")
  void aTunnelCostsItsConstant() {
    assertThat(times.seconds(List.of(TUNNEL), DRIVE)).isEqualTo(300);
    assertThat(times.seconds(List.of(TUNNEL, JUMP), DRIVE)).isCloseTo(300 + 34, within(1e-9));
    assertThat(times.seconds(List.of(JUMP, TUNNEL, JUMP), DRIVE))
        .isCloseTo(34 + 300 + 42, within(1e-9));
  }

  @Test
  @DisplayName("staying at a place takes no time")
  void noSectionTakesNoTime() {
    assertThat(times.seconds(List.of(), DRIVE)).isZero();
  }
}
