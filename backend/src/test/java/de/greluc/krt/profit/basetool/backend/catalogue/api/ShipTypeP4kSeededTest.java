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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Which ship types the P4K ship seeding created (REQ-P4K-052): a type the pledge dataset created
 * carries the P4K's source too but is no seeded one (REQ-P4K-086).
 */
class ShipTypeP4kSeededTest {

  @ParameterizedTest
  @CsvSource({
    "P4K, false, true",
    "P4K, true, false",
    "UEX_ONLY, false, false",
    "UEX_ONLY, true, false",
    "WIKI_ONLY, false, false",
    "BOTH, false, false",
    "BOTH, true, false"
  })
  void onlyATypeTheP4kCreatedFromAShipRecordIsSeeded(
      GameItemSourceSystem sourceSystems, boolean rsiPledgeCreated, boolean expected) {
    ShipType shipType = new ShipType();
    shipType.setSourceSystems(sourceSystems);
    shipType.setRsiPledgeCreated(rsiPledgeCreated);

    assertThat(shipType.isP4kSeeded()).isEqualTo(expected);
  }
}
