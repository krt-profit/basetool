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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The hangar's loaner writes for other modules (REQ-HANGAR-042, REQ-HANGAR-044): each joins the
 * caller's transaction, holds the loaner against the relocation lock as a ship and records its
 * {@code HANGAR} audit event. A loaner's unit changes through {@link
 * ShipCommands#changeShipOrgUnit}; a caller that hides or shows takes {@link
 * ShipCommands#lockLoaners(UUID)} before it locks a loaner row.
 */
public interface LoanerCommands {

  /**
   * Writes the location and the fitted mark of one of the member's loaners under its version;
   * audited as {@code HANGAR_SHIP_UPDATED} with {@code loaner=true} when a field changed.
   *
   * @param member the loaner's holder
   * @param loanerId the loaner's row id
   * @param locationId the location, or {@code null} for none
   * @param fitted whether the loaner is fitted
   * @param version the loaner's version the caller last saw
   * @return the loaner after the write
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no loaner has the
   *     id
   * @throws org.springframework.security.access.AccessDeniedException when the loaner belongs to
   *     another member
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @NotNull
  Ship updateLoaner(
      @NotNull UUID member,
      @NotNull UUID loanerId,
      @Nullable UUID locationId,
      boolean fitted,
      long version);

  /**
   * Hides or shows one of the member's loaners; a hide releases the loaner from the units of
   * unfinished missions with the gap notice. Audited as {@code HANGAR_LOANER_VISIBILITY_CHANGED}
   * when the mark changed.
   *
   * @param member the loaner's holder
   * @param loanerId the loaner's row id
   * @param hidden {@code true} to hide it, {@code false} to show it again
   * @return how many mission units released the loaner; 0 for a show or an unchanged mark
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no loaner has the
   *     id
   * @throws org.springframework.security.access.AccessDeniedException when the loaner belongs to
   *     another member
   */
  int setLoanerHidden(@NotNull UUID member, @NotNull UUID loanerId, boolean hidden);
}
