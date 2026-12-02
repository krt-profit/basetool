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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The strict item comparison and the UEX-to-game-row comparison of a merge by name (REQ-DATA-044).
 */
class ItemIdentityCompatibilityTest {

  /** The P4K GUID of the game's placeholder manufacturer "Unknown". */
  private static final UUID UNKNOWN_GUID = UUID.fromString("587a3cae-5e66-4f22-b0fc-1a47d41cafef");

  @ParameterizedTest
  @CsvSource({"CLOTHING, ARMOR", "VEHICLE_WEAPON, VEHICLE_ITEM"})
  void aUexKindFiledUnderTheGameRowsKindAgreesOnlyForAUexListing(
      GameItemKind uexKind, GameItemKind gameKind) {
    GameItem gameRow = item(gameKind, null, null);

    assertThat(ItemIdentityCompatibility.matchesUexListing(gameRow, uexKind, null, null)).isTrue();
    assertThat(ItemIdentityCompatibility.matches(gameRow, uexKind, null, null)).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "ARMOR, CLOTHING",
    "VEHICLE_ITEM, VEHICLE_WEAPON",
    "CLOTHING, WEAPON",
    "VEHICLE_WEAPON, ARMOR"
  })
  void anyOtherKindPairStillRefusesAUexListing(GameItemKind uexKind, GameItemKind gameKind) {
    assertThat(
            ItemIdentityCompatibility.matchesUexListing(
                item(gameKind, null, null), uexKind, null, null))
        .isFalse();
  }

  @Test
  void aGameRowWhoseManufacturerComesFromTheGameFilesIgnoresTheUexManufacturer() {
    Manufacturer hardin = manufacturer(UUID.randomUUID());
    GameItem gameRow = item(GameItemKind.CLOTHING, hardin, hardin);
    Manufacturer makau = manufacturer(null);

    assertThat(
            ItemIdentityCompatibility.matchesUexListing(
                gameRow, GameItemKind.CLOTHING, makau, null))
        .isTrue();
    assertThat(ItemIdentityCompatibility.matches(gameRow, GameItemKind.CLOTHING, makau, null))
        .isFalse();
  }

  @Test
  void aGameRowWhoseManufacturerComesFromAnotherSourceStillRefusesAnotherUexManufacturer() {
    GameItem gameRow = item(GameItemKind.VEHICLE_ITEM, manufacturer(UUID.randomUUID()), null);

    assertThat(
            ItemIdentityCompatibility.matchesUexListing(
                gameRow, GameItemKind.VEHICLE_ITEM, manufacturer(null), null))
        .isFalse();
  }

  @Test
  void theUnknownManufacturerOnTheGameRowCountsAsNone() {
    GameItem gameRow = item(GameItemKind.VEHICLE_ITEM, manufacturer(UNKNOWN_GUID), null);
    Manufacturer rsi = manufacturer(UUID.randomUUID());

    assertThat(
            ItemIdentityCompatibility.matchesUexListing(
                gameRow, GameItemKind.VEHICLE_ITEM, rsi, null))
        .isTrue();
    assertThat(ItemIdentityCompatibility.matches(gameRow, GameItemKind.VEHICLE_ITEM, rsi, null))
        .isFalse();
  }

  @Test
  void theUnknownManufacturerOfTheUexListingCountsAsNone() {
    GameItem gameRow = item(GameItemKind.VEHICLE_ITEM, manufacturer(UUID.randomUUID()), null);

    assertThat(
            ItemIdentityCompatibility.matchesUexListing(
                gameRow, GameItemKind.VEHICLE_ITEM, manufacturer(UNKNOWN_GUID), null))
        .isTrue();
  }

  @Test
  void aUexListingWithTheGameRowsOwnFactsAgrees() {
    Manufacturer brand = manufacturer(null);
    GameItem gameRow = item(GameItemKind.WEAPON, brand, null);
    gameRow.setClassName("KLWE_Pistol_Energy_01");

    assertThat(
            ItemIdentityCompatibility.matchesUexListing(
                gameRow, GameItemKind.WEAPON, brand, "klwe_pistol_energy_01"))
        .isTrue();
  }

  @Test
  void anotherEngineClassStillRefusesAUexListing() {
    GameItem gameRow = item(GameItemKind.WEAPON, null, null);
    gameRow.setClassName("KLWE_Pistol_Energy_01");

    assertThat(
            ItemIdentityCompatibility.matchesUexListing(
                gameRow, GameItemKind.WEAPON, null, "KLWE_Pistol_Energy_01_Tint"))
        .isFalse();
  }

  private static GameItem item(
      GameItemKind kind,
      @Nullable Manufacturer manufacturer,
      @Nullable Manufacturer p4kManufacturer) {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setKind(kind);
    item.setManufacturer(manufacturer);
    item.setP4kManufacturer(p4kManufacturer);
    return item;
  }

  private static Manufacturer manufacturer(@Nullable UUID p4kUuid) {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(UUID.randomUUID());
    manufacturer.setP4kUuid(p4kUuid);
    return manufacturer;
  }
}
