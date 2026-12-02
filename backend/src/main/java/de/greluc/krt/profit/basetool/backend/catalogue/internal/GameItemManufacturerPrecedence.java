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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides when UEX writes a game item's manufacturer: never on a row whose manufacturer the game
 * files set (REQ-P4K-017), and the placeholder manufacturer "Unknown" never over a known one
 * (REQ-DATA-044).
 */
public final class GameItemManufacturerPrecedence {

  /**
   * The P4K GUID of the game's placeholder manufacturer "Unknown" (record {@code
   * scitemmanufacturer/unkn}, code {@code UNKN}), which names no brand.
   */
  private static final UUID UNKNOWN_MANUFACTURER_GUID =
      UUID.fromString("587a3cae-5e66-4f22-b0fc-1a47d41cafef");

  private GameItemManufacturerPrecedence() {}

  /**
   * Writes the manufacturer a UEX listing names onto a row without a game-file manufacturer; the
   * placeholder only fills a row that has none.
   *
   * @param item managed catalogue item
   * @param uexManufacturer the manufacturer the UEX company resolves to, or {@code null}
   */
  static void applyUexManufacturer(@NotNull GameItem item, @Nullable Manufacturer uexManufacturer) {
    if (uexManufacturer == null || item.getP4kManufacturer() != null) {
      return;
    }
    Manufacturer own = item.getManufacturer();
    if (own == null
        || (!Objects.equals(own.getId(), uexManufacturer.getId())
            && !isPlaceholder(uexManufacturer))) {
      item.setManufacturer(uexManufacturer);
    }
  }

  /**
   * Tells whether a manufacturer is the game's placeholder "Unknown"; reading its P4K GUID loads a
   * lazy manufacturer.
   *
   * @param manufacturer the manufacturer, or {@code null}
   * @return {@code true} only for the row holding the placeholder's P4K GUID
   */
  @Contract("null -> false")
  static boolean isPlaceholder(@Nullable Manufacturer manufacturer) {
    return manufacturer != null && UNKNOWN_MANUFACTURER_GUID.equals(manufacturer.getP4kUuid());
  }
}
