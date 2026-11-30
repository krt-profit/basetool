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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import org.jetbrains.annotations.NotNull;

/**
 * What one catalogue trigger did to the members' loaners, which its own audit event carries as
 * totals and the administrator's toast names (REQ-HANGAR-036, REQ-HANGAR-040, REQ-AUDIT-001).
 *
 * @param members how many members' loaners changed
 * @param loanersAdded how many loaners the members newly hold
 * @param loanersRemoved how many loaners the members stopped holding
 * @param detachedUnits how many mission units the removed loaners left, each with its gap notice
 */
public record LoanerGrantOutcome(
    int members, int loanersAdded, int loanersRemoved, int detachedUnits) {

  /** The outcome of a trigger that changed no member's loaners. */
  public static final LoanerGrantOutcome NONE = new LoanerGrantOutcome(0, 0, 0, 0);

  /**
   * Adds the outcome another observer reported for the same trigger.
   *
   * @param other the other observer's outcome
   * @return the sum of both
   */
  @NotNull
  public LoanerGrantOutcome plus(@NotNull LoanerGrantOutcome other) {
    return new LoanerGrantOutcome(
        members + other.members,
        loanersAdded + other.loanersAdded,
        loanersRemoved + other.loanersRemoved,
        detachedUnits + other.detachedUnits);
  }

  /**
   * Adds the totals to the details of the trigger's own audit event.
   *
   * @param details the event's details
   * @return the same details with {@code members}, {@code loanersAdded} and {@code loanersRemoved}
   */
  @NotNull
  public AuditDetails addTo(@NotNull AuditDetails details) {
    return details
        .with("members", members)
        .with("loanersAdded", loanersAdded)
        .with("loanersRemoved", loanersRemoved);
  }
}
