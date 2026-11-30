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

import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerWriteRefusedException;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;

/**
 * The one rule for the writes a loaner does not take (REQ-HANGAR-035), beside {@link
 * ShipOriginRules}: the system keeps a loaner's type, a loaner has no name, insurance, origin or
 * pledge data, and only the reconciler removes it. A write that changes any of these on a loaner is
 * refused; its location, fitted mark and unit stay writable. Every other ship passes.
 */
final class LoanerWriteRules {

  private LoanerWriteRules() {}

  /**
   * Refuses an edit that would give a loaner a name, an insurance, another type or an origin.
   *
   * @param ship the ship the edit names
   * @param dto the edit
   * @throws LoanerWriteRefusedException when the ship is a loaner and the edit changes one of them
   */
  static void requireWritable(@NotNull Ship ship, @NotNull ShipRequestDto dto) {
    if (!ship.isLoaner()) {
      return;
    }
    boolean named = dto.name() != null && !dto.name().isBlank();
    boolean retyped = !Objects.equals(ship.getShipType().getId(), dto.shipTypeId());
    if (named || dto.insurance() != null || retyped || dto.origin() != null) {
      throw new LoanerWriteRefusedException();
    }
  }

  /**
   * Refuses the deletion of a loaner, which leaves only when the member stops holding it.
   *
   * @param ship the ship a delete names
   * @throws LoanerWriteRefusedException when the ship is a loaner
   */
  static void requireDeletable(@NotNull Ship ship) {
    if (ship.isLoaner()) {
      throw new LoanerWriteRefusedException();
    }
  }
}
