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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The rule which ship types the pickers offer, which a member may hold, and the write guards on
 * them (REQ-P4K-080).
 */
class OfferedShipTypesTest {

  private static final Instant STAMPED = Instant.parse("2026-01-01T00:00:00Z");

  /**
   * Builds a ship type the P4K matched, offered unless a test changes it.
   *
   * @return the ship type, with an id of its own
   */
  private static ShipType listed() {
    ShipType shipType = new ShipType();
    shipType.setId(UUID.randomUUID());
    shipType.setName("Listed ship");
    shipType.setP4kUuid(UUID.randomUUID());
    return shipType;
  }

  /**
   * The ship types no picker offers: one the game files do not list, a hidden, a swept and one
   * hidden through a review case.
   *
   * @return the ship types
   */
  static Stream<ShipType> notOffered() {
    ShipType unknownToTheGame = listed();
    unknownToTheGame.setP4kUuid(null);
    ShipType hidden = listed();
    hidden.setHidden(true);
    ShipType swept = listed();
    swept.setP4kDeletedAt(STAMPED);
    ShipType hiddenByReview = listed();
    hiddenByReview.setP4kHiddenAt(STAMPED);
    return Stream.of(unknownToTheGame, hidden, swept, hiddenByReview);
  }

  @Test
  void aListedShipTypeIsOffered() {
    ShipType offered = listed();

    assertThat(OfferedShipTypes.isOffered(offered)).isTrue();
    assertThat(OfferedShipTypes.isNotInGame(offered)).isFalse();
    assertThat(OfferedShipTypes.requireOffered(offered)).isSameAs(offered);
  }

  @ParameterizedTest
  @MethodSource("notOffered")
  void aShipTypeNoPickerOffersIsRefused(ShipType shipType) {
    assertThat(OfferedShipTypes.isOffered(shipType)).isFalse();
    assertThatThrownBy(() -> OfferedShipTypes.requireOffered(shipType))
        .isInstanceOf(ShipTypeNotOfferedException.class);
  }

  @Test
  void onlyAShipTypeWithoutAP4kGuidIsNotInTheGame() {
    ShipType unknownToTheGame = listed();
    unknownToTheGame.setP4kUuid(null);
    ShipType hidden = listed();
    hidden.setHidden(true);

    assertThat(OfferedShipTypes.isNotInGame(unknownToTheGame)).isTrue();
    assertThat(OfferedShipTypes.isNotInGame(hidden)).isFalse();
  }

  @ParameterizedTest
  @MethodSource("notOffered")
  void anEntryKeepingItsShipTypeStaysEditable(ShipType shipType) {
    ShipType sameRowLoadedAgain = listed();
    sameRowLoadedAgain.setId(shipType.getId());

    assertThat(OfferedShipTypes.requireOfferedOrCurrent(shipType, sameRowLoadedAgain))
        .isSameAs(shipType);
  }

  @ParameterizedTest
  @MethodSource("notOffered")
  void anEntryChangingToAShipTypeNoPickerOffersIsRefused(ShipType shipType) {
    assertThatThrownBy(() -> OfferedShipTypes.requireOfferedOrCurrent(shipType, listed()))
        .isInstanceOf(ShipTypeNotOfferedException.class);
    assertThatThrownBy(() -> OfferedShipTypes.requireOfferedOrCurrent(shipType, null))
        .isInstanceOf(ShipTypeNotOfferedException.class);
  }

  @Test
  void anEntryChangingToAnOfferedShipTypePasses() {
    ShipType offered = listed();
    ShipType current = listed();
    current.setP4kUuid(null);

    assertThat(OfferedShipTypes.requireOfferedOrCurrent(offered, current)).isSameAs(offered);
  }

  /**
   * Builds a concept ship without a P4K GUID, marked by the override.
   *
   * @return the ship type, with an id of its own
   */
  private static ShipType conceptShip() {
    ShipType shipType = listed();
    shipType.setP4kUuid(null);
    return ConceptOverrideFixtures.withOverride(shipType, ConceptOverride.CONCEPT_SHIP);
  }

  @Test
  void aHangarWriteSetsAnOfferedTypeOrAConceptShip() {
    ShipType offered = listed();
    ShipType concept = conceptShip();

    assertThat(OfferedShipTypes.requireHoldable(offered)).isSameAs(offered);
    assertThat(OfferedShipTypes.requireHoldable(concept)).isSameAs(concept);
    assertThat(OfferedShipTypes.requireHoldableOrCurrent(concept, listed())).isSameAs(concept);
    assertThat(OfferedShipTypes.requireHoldableOrCurrent(offered, null)).isSameAs(offered);
  }

  @Test
  void aHangarWriteRefusesAHiddenConceptShipAndATypeNeitherOfferedNorAConceptShip() {
    ShipType hiddenConcept = conceptShip();
    hiddenConcept.setHidden(true);
    ShipType notInGame = listed();
    notInGame.setP4kUuid(null);

    assertThatThrownBy(() -> OfferedShipTypes.requireHoldable(hiddenConcept))
        .isInstanceOf(ShipTypeNotOfferedException.class);
    assertThatThrownBy(() -> OfferedShipTypes.requireHoldableOrCurrent(notInGame, listed()))
        .isInstanceOf(ShipTypeNotOfferedException.class);
  }

  @Test
  void aHangarEntryKeepingATypeItMayNoLongerHoldStaysEditable() {
    ShipType hiddenConcept = conceptShip();
    hiddenConcept.setHidden(true);
    ShipType sameRowLoadedAgain = listed();
    sameRowLoadedAgain.setId(hiddenConcept.getId());

    assertThat(OfferedShipTypes.requireHoldableOrCurrent(hiddenConcept, sameRowLoadedAgain))
        .isSameAs(hiddenConcept);
  }

  @Test
  void theRefusalCarriesItsCodeAndStatus() {
    ShipTypeNotOfferedException refusal = new ShipTypeNotOfferedException();

    assertThat(refusal.code()).isEqualTo("CATALOGUE_SHIP_TYPE_NOT_OFFERED");
    assertThat(refusal.status().value()).isEqualTo(400);
  }
}
