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

import java.util.Comparator;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Slim ship-type reference that names a type in the page's language (REQ-P4K-023), for lists of
 * types such as the loaners a ship grants (REQ-HANGAR-042).
 *
 * @param id the ship type's id
 * @param name its name
 * @param nameDe its German name, or {@code null}
 */
public record ShipTypeNameDto(@NotNull UUID id, @NotNull String name, @Nullable String nameDe) {

  /** Orders references by their English name, case-insensitively, then by id. */
  public static final Comparator<ShipTypeNameDto> BY_NAME =
      Comparator.comparing(ShipTypeNameDto::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(ShipTypeNameDto::id);

  /**
   * Projects a ship type.
   *
   * @param shipType the ship type
   * @return its reference
   */
  public static @NotNull ShipTypeNameDto of(@NotNull ShipType shipType) {
    return new ShipTypeNameDto(shipType.getId(), shipType.getName(), shipType.getNameDe());
  }
}
