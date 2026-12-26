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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** Covers the number a taken name gets (REQ-LOADOUT-039). */
class LoadoutNamesTest {

  @Test
  void aFreeName_staysAsItIs() {
    assertThat(LoadoutNames.free("Escort", Set.of("Racing")::contains)).isEqualTo("Escort");
  }

  @Test
  void aTakenName_getsTheFirstFreeNumberFromTwoOn() {
    assertThat(LoadoutNames.free("Escort", Set.of("Escort")::contains)).isEqualTo("Escort (2)");
    assertThat(LoadoutNames.free("Escort", Set.of("Escort", "Escort (2)")::contains))
        .isEqualTo("Escort (3)");
  }

  @Test
  void aLongName_isCutSoThatTheNumberFits_andNoCharacterIsHalved() {
    String longest = "a".repeat(60);
    assertThat(LoadoutNames.free(longest, longest::equals)).isEqualTo("a".repeat(56) + " (2)");

    String emoji = "a".repeat(55) + "\uD83D\uDE80" + "abc";
    assertThat(LoadoutNames.free(emoji, emoji::equals)).isEqualTo("a".repeat(55) + " (2)");
  }
}
