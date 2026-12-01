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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A grouped form of the article names several ships and is confirmed on its own (REQ-HANGAR-028).
 */
class LoanerTextFormsTest {

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Hull D, E",
        "Pulse (+ LX)",
        "X1 (+ Velocity, Force)",
        "Idris-M & P",
        "Carrack w/ C8X / Carrack Expedition w/C8X",
        "600i Explorer and Executive",
        "G12 Variants",
        "Cyclone variants"
      })
  void aCommaPlusAmpersandSlashAndOrVariantsMarkAGroupedForm(String text) {
    assertThat(LoanerTextForms.isGrouped(text)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"Nautilus", "S-65 Stingray", "Mustang Alpha", "F7C-M Super Hornet", "Andromeda"})
  void aSingleShipIsNoGroupedForm(String text) {
    assertThat(LoanerTextForms.isGrouped(text)).isFalse();
  }
}
