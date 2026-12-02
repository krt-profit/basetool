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
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** When UEX writes a game item's manufacturer, and what the placeholder "Unknown" may replace. */
class GameItemManufacturerPrecedenceTest {

  /** The P4K GUID of the game's placeholder manufacturer "Unknown". */
  private static final UUID UNKNOWN_GUID = UUID.fromString("587a3cae-5e66-4f22-b0fc-1a47d41cafef");

  @Test
  void uexNeverWritesOverTheManufacturerTheGameFilesSet() {
    Manufacturer hardin = manufacturer(UUID.randomUUID());
    GameItem item = item(hardin);
    item.setP4kManufacturer(hardin);

    GameItemManufacturerPrecedence.applyUexManufacturer(item, manufacturer(null));

    assertThat(item.getManufacturer()).isSameAs(hardin);
  }

  @Test
  void uexReplacesAnotherKnownManufacturerOnARowWithoutAGameFileOne() {
    GameItem item = item(manufacturer(null));
    Manufacturer rsi = manufacturer(null);

    GameItemManufacturerPrecedence.applyUexManufacturer(item, rsi);

    assertThat(item.getManufacturer()).isSameAs(rsi);
  }

  @Test
  void uexReplacesThePlaceholderWithABrand() {
    GameItem item = item(manufacturer(UNKNOWN_GUID));
    Manufacturer rsi = manufacturer(null);

    GameItemManufacturerPrecedence.applyUexManufacturer(item, rsi);

    assertThat(item.getManufacturer()).isSameAs(rsi);
  }

  @Test
  void thePlaceholderNeverReplacesAKnownManufacturer() {
    Manufacturer brand = manufacturer(null);
    GameItem item = item(brand);

    GameItemManufacturerPrecedence.applyUexManufacturer(item, manufacturer(UNKNOWN_GUID));

    assertThat(item.getManufacturer()).isSameAs(brand);
  }

  @Test
  void thePlaceholderFillsARowWithoutAManufacturer() {
    GameItem item = item(null);
    Manufacturer unknown = manufacturer(UNKNOWN_GUID);

    GameItemManufacturerPrecedence.applyUexManufacturer(item, unknown);

    assertThat(item.getManufacturer()).isSameAs(unknown);
  }

  @Test
  void aListingWithoutAManufacturerChangesNothing() {
    Manufacturer brand = manufacturer(null);
    GameItem item = item(brand);

    GameItemManufacturerPrecedence.applyUexManufacturer(item, null);

    assertThat(item.getManufacturer()).isSameAs(brand);
  }

  @Test
  void onlyTheRowHoldingThePlaceholdersGuidIsThePlaceholder() {
    assertThat(GameItemManufacturerPrecedence.isPlaceholder(manufacturer(UNKNOWN_GUID))).isTrue();
    assertThat(GameItemManufacturerPrecedence.isPlaceholder(manufacturer(UUID.randomUUID())))
        .isFalse();
    assertThat(GameItemManufacturerPrecedence.isPlaceholder(manufacturer(null))).isFalse();
    assertThat(GameItemManufacturerPrecedence.isPlaceholder(null)).isFalse();
  }

  private static GameItem item(@Nullable Manufacturer manufacturer) {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setManufacturer(manufacturer);
    return item;
  }

  private static Manufacturer manufacturer(@Nullable UUID p4kUuid) {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(UUID.randomUUID());
    manufacturer.setName("Maker " + manufacturer.getId());
    manufacturer.setP4kUuid(p4kUuid);
    return manufacturer;
  }
}
