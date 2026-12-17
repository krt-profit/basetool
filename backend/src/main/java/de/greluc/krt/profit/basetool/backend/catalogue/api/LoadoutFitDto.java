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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A catalogue item judged against one loadout port (REQ-P4K-103).
 *
 * @param itemId the catalogue item
 * @param name the item's name
 * @param nameDe the item's German name, or {@code null} (REQ-P4K-023)
 * @param type the item's type in the game files, or {@code null}
 * @param subType the item's subtype in the game files, or {@code null}
 * @param size the item's size in the game files, or {@code null}
 * @param factoryOccupant whether the port holds the item from the factory
 * @param verdict whether the item fits the port
 * @param reasons why it does not fit or cannot be verified, empty when it fits
 */
public record LoadoutFitDto(
    @NotNull UUID itemId,
    @NotNull String name,
    @Nullable String nameDe,
    @Nullable String type,
    @Nullable String subType,
    @Nullable Integer size,
    boolean factoryOccupant,
    @NotNull LoadoutFitVerdict verdict,
    @NotNull @Unmodifiable List<LoadoutFitReason> reasons) {

  /**
   * Copies the reasons.
   *
   * @param itemId the catalogue item
   * @param name the item's name
   * @param nameDe the item's German name
   * @param type the item's type
   * @param subType the item's subtype
   * @param size the item's size
   * @param factoryOccupant whether the port holds the item from the factory
   * @param verdict whether the item fits the port
   * @param reasons why it does not fit or cannot be verified
   */
  public LoadoutFitDto {
    reasons = List.copyOf(reasons);
  }
}
