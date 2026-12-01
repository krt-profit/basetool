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

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The concept-ship mark, the holdable ship types and the type status (REQ-P4K-080, REQ-P4K-081):
 * the override decides, a concept ship is held but never offered, and every type carries one
 * status.
 */
class ConceptShipsTest {

  private static final Instant STAMPED = Instant.parse("2026-01-01T00:00:00Z");

  /**
   * Builds a ship type the P4K matched, with the given override.
   *
   * @param override the administrator's override
   * @return a matched type that holds a P4K GUID
   */
  private static ShipType listed(ConceptOverride override) {
    ShipType shipType = new ShipType();
    shipType.setId(UUID.randomUUID());
    shipType.setName("Concept rule ship");
    shipType.setP4kUuid(UUID.randomUUID());
    shipType.setConceptOverride(override);
    return shipType;
  }

  /**
   * Builds a ship type only UEX or the Wiki wrote, with the given override.
   *
   * @param override the administrator's override
   * @return a type that holds no P4K GUID
   */
  private static ShipType withoutGuid(ConceptOverride override) {
    ShipType shipType = listed(override);
    shipType.setP4kUuid(null);
    return shipType;
  }

  @Test
  void theOverrideConceptShipMarksAType_alsoOneTheGameFilesList() {
    assertThat(ConceptShips.isConceptShip(listed(ConceptOverride.CONCEPT_SHIP))).isTrue();
    assertThat(ConceptShips.isConceptShip(withoutGuid(ConceptOverride.CONCEPT_SHIP))).isTrue();
  }

  @Test
  void onAutomaticAndOnFlightReady_noTypeIsAConceptShip() {
    assertThat(ConceptShips.isConceptShip(listed(ConceptOverride.AUTOMATIC))).isFalse();
    assertThat(ConceptShips.isConceptShip(withoutGuid(ConceptOverride.AUTOMATIC))).isFalse();
    assertThat(ConceptShips.isConceptShip(listed(ConceptOverride.FLIGHT_READY))).isFalse();
    assertThat(ConceptShips.isConceptShip(withoutGuid(ConceptOverride.FLIGHT_READY))).isFalse();
  }

  @Test
  void theMatrixMarksATypeWithoutAGuidThatItListsAsGrantingLoaners() {
    ShipType kraken = withoutGuid(ConceptOverride.AUTOMATIC);
    kraken.setLoanerMatrixGrants(true);

    assertThat(ConceptShips.sourcesMark(kraken)).isTrue();
    assertThat(ConceptShips.isConceptShip(kraken)).isTrue();
    assertThat(ConceptShips.typeStatus(kraken)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(OfferedShipTypes.isHoldable(kraken)).isTrue();
  }

  @Test
  void theGuidGuardKeepsTheMatrixFromMarkingATypeTheGameFilesList() {
    ShipType mustang = listed(ConceptOverride.AUTOMATIC);
    mustang.setLoanerMatrixGrants(true);

    assertThat(ConceptShips.sourcesMark(mustang)).isFalse();
    assertThat(ConceptShips.typeStatus(mustang)).isEqualTo(ShipTypeStatus.FLIGHT_READY);
    assertThat(OfferedShipTypes.isOffered(mustang)).isTrue();
  }

  @Test
  void theOverrideFlightReadyOverrulesTheMatrix_andContradictsIt() {
    ShipType odin = withoutGuid(ConceptOverride.FLIGHT_READY);
    odin.setLoanerMatrixGrants(true);

    assertThat(ConceptShips.isConceptShip(odin)).isFalse();
    assertThat(ConceptShips.typeStatus(odin)).isEqualTo(ShipTypeStatus.NOT_IN_GAME);
    assertThat(ConceptShips.contradictsSources(odin)).isTrue();
    assertThat(ConceptShips.sourcesStatus(odin)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
  }

  @Test
  void aConceptShipIsNeitherOfferedNorSetAnew_butHoldable() {
    ShipType javelin = listed(ConceptOverride.CONCEPT_SHIP);

    assertThat(OfferedShipTypes.isOffered(javelin)).isFalse();
    assertThat(OfferedShipTypes.isHoldable(javelin)).isTrue();
  }

  @Test
  void aConceptShipStaysHoldableWithoutAGuidAndWhenRetired() {
    ShipType retired = listed(ConceptOverride.CONCEPT_SHIP);
    retired.setP4kDeletedAt(STAMPED);

    assertThat(OfferedShipTypes.isHoldable(withoutGuid(ConceptOverride.CONCEPT_SHIP))).isTrue();
    assertThat(OfferedShipTypes.isHoldable(retired)).isTrue();
  }

  @Test
  void aHiddenConceptShipIsNotHoldable() {
    ShipType hidden = listed(ConceptOverride.CONCEPT_SHIP);
    hidden.setHidden(true);

    assertThat(OfferedShipTypes.isHoldable(hidden)).isFalse();
  }

  @Test
  void anOfferedTypeIsHoldable_andATypeNeitherOfferedNorConceptIsNot() {
    ShipType flightReady = listed(ConceptOverride.FLIGHT_READY);
    ShipType swept = listed(ConceptOverride.AUTOMATIC);
    swept.setP4kDeletedAt(STAMPED);

    assertThat(OfferedShipTypes.isOffered(flightReady)).isTrue();
    assertThat(OfferedShipTypes.isHoldable(flightReady)).isTrue();
    assertThat(OfferedShipTypes.isHoldable(withoutGuid(ConceptOverride.AUTOMATIC))).isFalse();
    assertThat(OfferedShipTypes.isHoldable(withoutGuid(ConceptOverride.FLIGHT_READY))).isFalse();
    assertThat(OfferedShipTypes.isHoldable(swept)).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "true, AUTOMATIC, FLIGHT_READY",
    "true, FLIGHT_READY, FLIGHT_READY",
    "true, CONCEPT_SHIP, CONCEPT_SHIP",
    "false, AUTOMATIC, NOT_IN_GAME",
    "false, FLIGHT_READY, NOT_IN_GAME",
    "false, CONCEPT_SHIP, CONCEPT_SHIP"
  })
  void everyTypeCarriesOneStatus(
      boolean holdsGuid, ConceptOverride override, ShipTypeStatus expected) {
    ShipType shipType = holdsGuid ? listed(override) : withoutGuid(override);

    assertThat(ConceptShips.typeStatus(shipType)).isEqualTo(expected);
  }

  @Test
  void aRetiredOrHiddenTypeKeepsTheStatusItsMarkAndGuidGive() {
    ShipType retired = listed(ConceptOverride.AUTOMATIC);
    retired.setP4kDeletedAt(STAMPED);
    retired.setHidden(true);

    assertThat(ConceptShips.typeStatus(retired)).isEqualTo(ShipTypeStatus.FLIGHT_READY);
  }

  @Test
  void onlyAnOverrideThatForcesWhatNoSourceSaysContradictsTheSources() {
    assertThat(ConceptShips.contradictsSources(listed(ConceptOverride.CONCEPT_SHIP))).isTrue();
    assertThat(ConceptShips.contradictsSources(withoutGuid(ConceptOverride.CONCEPT_SHIP))).isTrue();
    assertThat(ConceptShips.contradictsSources(listed(ConceptOverride.FLIGHT_READY))).isFalse();
    assertThat(ConceptShips.contradictsSources(listed(ConceptOverride.AUTOMATIC))).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "AUTOMATIC, false, false, false",
    "AUTOMATIC, true, true, false",
    "CONCEPT_SHIP, false, true, true",
    "CONCEPT_SHIP, true, true, false",
    "FLIGHT_READY, false, false, false",
    "FLIGHT_READY, true, false, true"
  })
  void theOverrideResolvesTheSourcesVerdict(
      ConceptOverride override, boolean sourcesMark, boolean concept, boolean contradicts) {
    assertThat(override.resolve(sourcesMark)).isEqualTo(concept);
    assertThat(override.contradicts(sourcesMark)).isEqualTo(contradicts);
  }
}
