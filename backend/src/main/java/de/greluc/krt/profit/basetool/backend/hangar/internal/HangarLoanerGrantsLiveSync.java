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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantsObserver;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refreshes the open unit overviews when a catalogue trigger changed what concept ships grant
 * (REQ-HANGAR-013): the box „Nicht flugbereit" names the loaners of each concept type, so every
 * unit holding a concept ship of a type the trigger regranted and the all-units room hear the
 * trigger once after the commit; a trigger that regranted no held concept type announces nothing. A
 * member the daily repair run repaired announces the units of their concept ships ({@link
 * LoanerRepairRun}). The loaners a trigger adds or ends announce their own units through the
 * reconcile ({@link LoanerHoldings}).
 */
@Component
@RequiredArgsConstructor
public class HangarLoanerGrantsLiveSync implements LoanerGrantsObserver {

  private final ShipRepository shipRepository;
  private final HangarUnitLiveSync unitLiveSync;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoanerGrantOutcome loanerGrantsChanged(
      @NotNull LoanerGrantTrigger trigger,
      @NotNull List<ShipTypeStatusChange> changes,
      @NotNull Set<UUID> regranted) {
    if (!regranted.isEmpty()) {
      announce(shipRepository.findOrgUnitIdsOfConceptShips(regranted));
    }
    return LoanerGrantOutcome.NONE;
  }

  /**
   * Refreshes the open overview of every unit holding a concept ship of a member whose loaners the
   * daily repair run changed, and the all-units room once; a member without a concept ship
   * announces nothing from it. The run cannot tell which trigger left the member's loaners stale,
   * so it names every unit whose box names the member's grants.
   *
   * @param member the repaired member
   */
  void memberRepaired(@NotNull UUID member) {
    announce(shipRepository.findOrgUnitIdsOfConceptShipsOwnedBy(member));
  }

  /**
   * Announces the given units and the all-units room after the commit; no unit announces nothing.
   *
   * @param units the units holding the concept ships, a {@code null} entry for a ship without one
   */
  private void announce(@NotNull List<@Nullable UUID> units) {
    if (!units.isEmpty()) {
      unitLiveSync.unitsChanged(units.stream().filter(Objects::nonNull).toList());
    }
  }
}
