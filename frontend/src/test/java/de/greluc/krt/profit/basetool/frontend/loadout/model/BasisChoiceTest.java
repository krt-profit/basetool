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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** How the option of the comparison is read (REQ-LCALC-008). */
class BasisChoiceTest {

  @ParameterizedTest
  @ValueSource(strings = {"DEFAULT", "WITHOUT_QUALITY"})
  void aFixedBasis_namesNoLoadout(String value) {
    BasisChoice choice = BasisChoice.of(value);

    assertThat(choice.basis().name()).isEqualTo(value);
    assertThat(choice.loadoutId()).isNull();
    assertThat(choice.value()).isEqualTo(value);
  }

  @Test
  void anId_namesAStoredLoadout() {
    UUID loadout = UUID.fromString("10ad0000-0000-4000-8000-000000000009");

    BasisChoice choice = BasisChoice.of(loadout.toString());

    assertThat(choice).isEqualTo(new BasisChoice(LoadoutBasis.LOADOUT, loadout));
    assertThat(choice.value()).isEqualTo(loadout.toString());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "LOADOUT", "something"})
  void anythingElse_isRefused(String value) {
    assertThatThrownBy(() -> BasisChoice.of(value)).isInstanceOf(IllegalArgumentException.class);
  }
}
