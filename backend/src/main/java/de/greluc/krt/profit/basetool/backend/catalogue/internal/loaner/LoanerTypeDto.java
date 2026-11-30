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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A ship type as the tab „Paare" names it, with the status its chip shows (REQ-HANGAR-040).
 *
 * @param id the ship type
 * @param name its name
 * @param typeStatus its status
 */
public record LoanerTypeDto(
    @NotNull UUID id, @NotNull String name, @NotNull ShipTypeStatus typeStatus) {

  /**
   * Names a ship type.
   *
   * @param shipType the ship type
   * @return its page form
   */
  static @NotNull LoanerTypeDto of(@NotNull ShipType shipType) {
    return new LoanerTypeDto(
        shipType.getId(), shipType.getName(), ConceptShips.typeStatus(shipType));
  }
}
