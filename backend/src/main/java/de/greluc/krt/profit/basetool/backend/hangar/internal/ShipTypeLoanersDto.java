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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNameDto;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The loaners one concept ship type grants under the applied loaner matrix revision, the hint of
 * the ship dialog „Gewährt Loaner: …" (REQ-HANGAR-042).
 *
 * @param shipTypeId the concept ship type
 * @param loaners the loaner types it grants, in name order, never empty
 */
public record ShipTypeLoanersDto(@NotNull UUID shipTypeId, @NotNull List<ShipTypeNameDto> loaners) {

  /**
   * Copies the list, so the record is immutable.
   *
   * @param shipTypeId the concept ship type
   * @param loaners the loaner types it grants
   */
  public ShipTypeLoanersDto {
    loaners = List.copyOf(loaners);
  }
}
