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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The ships a member can measure with (REQ-MAP-004).
 *
 * @param own their own ships that take a quantum drive, by name
 * @param types the ship types the pickers offer that take a quantum drive, by name
 */
public record MeasuringShipsDto(
    @NotNull @Unmodifiable List<OwnShip> own, @NotNull @Unmodifiable List<OfferedType> types) {

  /**
   * An own ship.
   *
   * @param id the stored ship
   * @param shipTypeId its type
   * @param name the name the member gave it, or {@code null}
   * @param typeName the English name of its type
   * @param typeNameDe the German name of its type, or {@code null}
   */
  public record OwnShip(
      @NotNull UUID id,
      @NotNull UUID shipTypeId,
      @Nullable String name,
      @NotNull String typeName,
      @Nullable String typeNameDe) {}

  /**
   * A ship type.
   *
   * @param id the ship type
   * @param name its English name
   * @param nameDe its German name, or {@code null}
   */
  public record OfferedType(@NotNull UUID id, @NotNull String name, @Nullable String nameDe) {}
}
