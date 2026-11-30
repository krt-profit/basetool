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

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reacts to a catalogue trigger that may have changed which loaners the members' ships grant,
 * inside the trigger's transaction and after its {@link ShipTypeStatusObserver}s (REQ-HANGAR-036):
 * a concept mark moved by the P4K import or an override, a revision applied, a mapping edit, a
 * ship-type merge (REQ-HANGAR-041). Each trigger calls every observer once, holding the
 * loaner-grants lock exclusively ({@link ShipTypeRepository#lockLoanerGrants()}), and names the
 * concept types whose grants it changed (REQ-HANGAR-013). Implemented by the hangar, which keeps
 * the loaners; every implementation joins the caller's transaction ({@code MANDATORY}).
 */
@ObserverSpi
public interface LoanerGrantsObserver {

  /**
   * The catalogue may have changed what the members' ships grant.
   *
   * @param trigger the catalogue trigger that may have changed the grants
   * @param changes the status changes the trigger handed its status observers, each type at most
   *     once; empty when it moved no concept mark
   * @param regranted the concept ship types whose granted loaners the trigger changed, a type that
   *     became or stopped being a concept ship included; every concept type when the trigger cannot
   *     tell what it started from
   * @return what the observer changed on the members' loaners
   */
  @NotNull
  LoanerGrantOutcome loanerGrantsChanged(
      @NotNull LoanerGrantTrigger trigger,
      @NotNull @Unmodifiable List<ShipTypeStatusChange> changes,
      @NotNull @Unmodifiable Set<UUID> regranted);
}
