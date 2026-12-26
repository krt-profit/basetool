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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.messages;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** How many digits an amount is written with. */
class QuantitiesTest {

  private final Quantities quantities = new Quantities(messages());

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "12345.6 | 12.346",
        "99.456 | 99,46",
        "1.005 | 1",
        "0.9996 | 1",
        "0.4347826 | 0,435",
        "0.0137 | 0,0137",
        "0.003 | 0,003",
        "-0.0137 | -0,0137",
        "0 | 0"
      })
  void anAmount_isWrittenWithTheDigitsAReaderNeeds(double amount, String written) {
    assertThat(quantities.plain(amount, Locale.GERMAN)).isEqualTo(written);
  }

  @Test
  void aQuantumSpeed_isWrittenInKilometresPerSecond() {
    assertThat(quantities.quantumSpeed(283_046_000.0, Locale.GERMAN)).isEqualTo("283.046 km/s");
  }

  @Test
  void whatRoundingLeavesOfEqualSums_readsAsZero() {
    assertThat(quantities.plain(0.1 + 0.2 - 0.3, Locale.GERMAN)).isEqualTo("0");
  }
}
