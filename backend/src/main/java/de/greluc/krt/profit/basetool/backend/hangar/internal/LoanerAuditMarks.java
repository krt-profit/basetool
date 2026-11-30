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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import java.util.Collection;
import org.jetbrains.annotations.NotNull;

/**
 * Marks the ship events of a write on loaners (REQ-HANGAR-042, REQ-AUDIT-001): an event about one
 * loaner carries {@code loaner=true}, a summary over a selection {@code loaners=n} when it holds
 * loaners; an event about ships only stays as it is.
 */
final class LoanerAuditMarks {

  private LoanerAuditMarks() {}

  /**
   * Marks the details of an event about one ship.
   *
   * @param ship the event's subject
   * @param details the event's details
   * @return the details with {@code loaner=true} for a loaner, unchanged otherwise
   */
  static @NotNull AuditDetails ofShip(@NotNull Ship ship, @NotNull AuditDetails details) {
    return ship.isLoaner() ? details.with("loaner", true) : details;
  }

  /**
   * Marks the details of a summary event over a selection.
   *
   * @param ships the ships the summary counts
   * @param details the summary's details
   * @return the details with the number of loaners among the ships, unchanged without one
   */
  static @NotNull AuditDetails ofShips(
      @NotNull Collection<Ship> ships, @NotNull AuditDetails details) {
    long loaners = ships.stream().filter(Ship::isLoaner).count();
    return loaners > 0 ? details.with("loaners", loaners) : details;
  }
}
