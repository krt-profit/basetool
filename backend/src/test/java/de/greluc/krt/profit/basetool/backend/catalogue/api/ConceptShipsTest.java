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
 * The concept-ship mark, the holdable ship types and the type status (REQ-P4K-080, REQ-P4K-081,
 * REQ-P4K-086): the override decides, a concept ship is held but never offered, and every type
 * carries one status.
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

  /**
   * Marks a ship type as listed by the pledge dataset with RSI's production stage.
   *
   * @param shipType the ship type
   * @param stage RSI's production stage, or {@code null}
   * @return {@code shipType}
   */
  private static ShipType pledgeListed(ShipType shipType, RsiProductionStatus stage) {
    shipType.setRsiPledgeListed(true);
    shipType.setRsiProductionStatus(stage);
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

  @ParameterizedTest
  @CsvSource({
    "false, false, false, false",
    "true, false, false, true",
    "true, true, false, false",
    "false, true, false, false",
    "false, false, true, true",
    "false, true, true, true",
    "true, true, true, true",
    "true, false, true, true"
  })
  void theMatrixMarksOnlyWithoutAGuid_andThePledgeDatasetMarksRegardlessOfTheGuid(
      boolean matrixGrants, boolean holdsGuid, boolean pledgeListed, boolean expected) {
    assertThat(ConceptShips.markOf(matrixGrants, holdsGuid, pledgeListed)).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "true, IN_CONCEPT, IN_CONCEPT",
    "true, IN_PRODUCTION, IN_PRODUCTION",
    "true, , CONCEPT_SHIP",
    "false, IN_CONCEPT, CONCEPT_SHIP",
    "false, IN_PRODUCTION, CONCEPT_SHIP",
    "false, , CONCEPT_SHIP"
  })
  void aConceptShipCarriesRsisStageOnlyWhileThePledgeDatasetListsItWithOne(
      boolean pledgeListed, RsiProductionStatus stage, ShipTypeStatus expected) {
    assertThat(ConceptShips.conceptStatus(pledgeListed, stage)).isEqualTo(expected);
  }

  @Test
  void thePledgeDatasetMarksATypeTheGameFilesList_withRsisStage() {
    ShipType polaris =
        pledgeListed(listed(ConceptOverride.AUTOMATIC), RsiProductionStatus.IN_PRODUCTION);

    assertThat(ConceptShips.sourcesMark(polaris)).isTrue();
    assertThat(ConceptShips.isConceptShip(polaris)).isTrue();
    assertThat(ConceptShips.typeStatus(polaris)).isEqualTo(ShipTypeStatus.IN_PRODUCTION);
    assertThat(ConceptShips.sourcesStatus(polaris)).isEqualTo(ShipTypeStatus.IN_PRODUCTION);
    assertThat(ConceptShips.contradictsSources(polaris)).isFalse();
    assertThat(OfferedShipTypes.isOffered(polaris)).isFalse();
    assertThat(OfferedShipTypes.isHoldable(polaris)).isTrue();
  }

  @Test
  void thePledgeDatasetMarksATypeWithoutAGuid_withRsisStage() {
    ShipType pioneer =
        pledgeListed(withoutGuid(ConceptOverride.AUTOMATIC), RsiProductionStatus.IN_CONCEPT);

    assertThat(ConceptShips.sourcesMark(pioneer)).isTrue();
    assertThat(ConceptShips.typeStatus(pioneer)).isEqualTo(ShipTypeStatus.IN_CONCEPT);
    assertThat(ConceptShips.sourcesStatus(pioneer)).isEqualTo(ShipTypeStatus.IN_CONCEPT);
    assertThat(OfferedShipTypes.isHoldable(pioneer)).isTrue();
  }

  @Test
  void aPledgeListedTypeWithoutAKnownStageIsAPlainConceptShip() {
    ShipType orion = pledgeListed(listed(ConceptOverride.AUTOMATIC), null);

    assertThat(ConceptShips.typeStatus(orion)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(ConceptShips.sourcesStatus(orion)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
  }

  @Test
  void theOverrideConceptShipKeepsRsisStageOfAPledgeListedType() {
    ShipType endeavor =
        pledgeListed(listed(ConceptOverride.CONCEPT_SHIP), RsiProductionStatus.IN_CONCEPT);

    assertThat(ConceptShips.typeStatus(endeavor)).isEqualTo(ShipTypeStatus.IN_CONCEPT);
    assertThat(ConceptShips.contradictsSources(endeavor)).isFalse();
    assertThat(OfferedShipTypes.isOffered(endeavor)).isFalse();
  }

  @Test
  void theOverrideFlightReadyOverrulesThePledgeDataset_andContradictsIt() {
    ShipType withGuid =
        pledgeListed(listed(ConceptOverride.FLIGHT_READY), RsiProductionStatus.IN_PRODUCTION);
    ShipType noGuid =
        pledgeListed(withoutGuid(ConceptOverride.FLIGHT_READY), RsiProductionStatus.IN_CONCEPT);

    assertThat(ConceptShips.isConceptShip(withGuid)).isFalse();
    assertThat(ConceptShips.typeStatus(withGuid)).isEqualTo(ShipTypeStatus.FLIGHT_READY);
    assertThat(ConceptShips.sourcesStatus(withGuid)).isEqualTo(ShipTypeStatus.IN_PRODUCTION);
    assertThat(ConceptShips.contradictsSources(withGuid)).isTrue();
    assertThat(OfferedShipTypes.isOffered(withGuid)).isTrue();
    assertThat(ConceptShips.typeStatus(noGuid)).isEqualTo(ShipTypeStatus.NOT_IN_GAME);
    assertThat(ConceptShips.sourcesStatus(noGuid)).isEqualTo(ShipTypeStatus.IN_CONCEPT);
  }

  @Test
  void aPendingMatrixRevisionDoesNotLiftThePledgeDatasetsMark() {
    ShipType galaxy =
        pledgeListed(withoutGuid(ConceptOverride.AUTOMATIC), RsiProductionStatus.IN_PRODUCTION);
    galaxy.setLoanerMatrixGrants(true);

    assertThat(ConceptShips.isConceptShipUnder(galaxy, false)).isTrue();
  }

  @ParameterizedTest
  @CsvSource({
    "FLIGHT_READY, false",
    "CONCEPT_SHIP, true",
    "IN_CONCEPT, true",
    "IN_PRODUCTION, true",
    "NOT_IN_GAME, false"
  })
  void everyConceptStageIsAConceptShipStatus(ShipTypeStatus status, boolean conceptShip) {
    assertThat(status.isConceptShip()).isEqualTo(conceptShip);
  }
}
