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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Derives the state the page shows for a text (REQ-HANGAR-027): a confirmed loaner text rests while
 * a ship type it maps to is no longer a flight-ready game type. The mapping stays and grants
 * nothing until the type qualifies again.
 */
final class LoanerTextStatuses {

  /** Non-instantiable static-helper holder. */
  private LoanerTextStatuses() {}

  /**
   * Returns the state of a text.
   *
   * @param text the stored text with its resolution and mapped types
   * @param shipTypes the ship types by id, every mapped one among them
   * @return the shown state
   */
  static @NotNull LoanerTextStatus status(
      @NotNull LoanerMatrixText text, @NotNull Map<UUID, ShipType> shipTypes) {
    return switch (text.getResolution()) {
      case OPEN -> LoanerTextStatus.OPEN;
      case IGNORED -> LoanerTextStatus.IGNORED;
      case CONFIRMED ->
          text.getShipTypeIds().stream()
                  .anyMatch(id ->
                      rests(
                          text.getKind(),
                          Objects.requireNonNull(
                              shipTypes.get(id), "a mapping names an existing ship type")))
              ? LoanerTextStatus.RESTING
              : LoanerTextStatus.CONFIRMED;
    };
  }

  /**
   * Whether a ship type a text maps to rests.
   *
   * @param kind the cell the text comes from
   * @param shipType the mapped ship type
   * @return {@code true} for a loaner text's type that is no flight-ready game type
   */
  static boolean rests(@NotNull LoanerTextKind kind, @NotNull ShipType shipType) {
    return kind == LoanerTextKind.LOANER && !LoanerTargets.qualifies(shipType);
  }
}
