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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** RSI's production stage of a pledge-listed ship type and the status it gives (REQ-P4K-086). */
class RsiProductionStatusTest {

  @ParameterizedTest
  @EnumSource(RsiProductionStatus.class)
  void withoutAnOtherStage_theStageStays(RsiProductionStatus stage) {
    assertThat(stage.earlier(null)).isSameAs(stage);
  }

  @ParameterizedTest
  @EnumSource(RsiProductionStatus.class)
  void aStageIsTheEarlierOfItselfAndItself(RsiProductionStatus stage) {
    assertThat(stage.earlier(stage)).isSameAs(stage);
  }

  @Test
  void theConceptStageIsEarlierThanProduction_fromEitherSide() {
    assertThat(RsiProductionStatus.IN_PRODUCTION.earlier(RsiProductionStatus.IN_CONCEPT))
        .isEqualTo(RsiProductionStatus.IN_CONCEPT);
    assertThat(RsiProductionStatus.IN_CONCEPT.earlier(RsiProductionStatus.IN_PRODUCTION))
        .isEqualTo(RsiProductionStatus.IN_CONCEPT);
  }

  @ParameterizedTest
  @CsvSource({"IN_CONCEPT, IN_CONCEPT", "IN_PRODUCTION, IN_PRODUCTION"})
  void everyStageGivesItsConceptShipStatus(RsiProductionStatus stage, ShipTypeStatus expected) {
    assertThat(stage.typeStatus()).isEqualTo(expected);
    assertThat(stage.typeStatus().isConceptShip()).isTrue();
  }
}
