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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A type RSI's pledge dataset lists in concept or in production is a concept ship like one whose
 * stage it does not give, so the pickers and the readiness treat all three alike (REQ-P4K-081,
 * REQ-P4K-086).
 */
class ShipTypeStatusTest {

  /**
   * Each status says whether it is one of a concept ship, and a ship type of that status is refused
   * by missions exactly when it is.
   *
   * @param status the ship type's status
   * @param concept whether the status is one of a concept ship
   */
  @ParameterizedTest
  @CsvSource({
    "CONCEPT_SHIP, true",
    "IN_CONCEPT, true",
    "IN_PRODUCTION, true",
    "FLIGHT_READY, false",
    "NOT_IN_GAME, false"
  })
  void theStagesOfThePledgeDatasetAreConceptShips(ShipTypeStatus status, boolean concept) {
    ShipTypeDto type =
        new ShipTypeDto(
            UUID.randomUUID(),
            "Galaxy",
            null,
            null,
            BigDecimal.ZERO,
            false,
            null,
            false,
            null,
            false,
            false,
            status,
            ConceptOverrideDto.AUTOMATIC);

    assertThat(status.isConceptShip()).isEqualTo(concept);
    assertThat(type.conceptShip()).isEqualTo(concept);
    assertThat(type.refusedByMissions()).isEqualTo(concept);
  }
}
