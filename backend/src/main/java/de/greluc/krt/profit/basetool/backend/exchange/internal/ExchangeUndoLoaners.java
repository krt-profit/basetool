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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto.LostLoadout;
import de.greluc.krt.profit.basetool.backend.hangar.api.HeldLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.api.HeldShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevisionReader;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Brings a member's loaners in line once an undo has set back every ship and loadout, so that a
 * loaner another ship of the undo grants stays, and tells which loadouts went with an ended one
 * (REQ-LXCH-008).
 */
@Component
@RequiredArgsConstructor
class ExchangeUndoLoaners {

  /** By the loaner's type, then by the loadout's name. */
  private static final Comparator<LostLoadout> LISTED =
      Comparator.comparing(LostLoadout::shipType).thenComparing(LostLoadout::loadout);

  private final HeldShipRepository ships;
  private final LoadoutRevisionReader loadouts;
  private final ShipCommands shipCommands;

  /**
   * Settles the loaners; the undo took the member's loaner locks at its start.
   *
   * @param member the member
   * @param bulk whether an administrator's bulk undo runs, whose loss the member hears of by a
   *     notice
   * @return the loadouts that went with the loaners the member no longer holds
   */
  @NotNull
  @Unmodifiable
  List<LostLoadout> settle(@NotNull UUID member, boolean bulk) {
    List<HeldLoaner> loaners = ships.findLoanersOf(member);
    Map<UUID, List<String>> names =
        loadouts.namesOnShips(member, loaners.stream().map(HeldLoaner::id).toList());
    shipCommands.settleLoanersAfterUndo(member, bulk);
    if (names.isEmpty()) {
      return List.of();
    }
    Set<UUID> kept =
        ships.findLoanersOf(member).stream()
            .map(HeldLoaner::id)
            .collect(Collectors.toUnmodifiableSet());
    return loaners.stream()
        .filter(loaner -> !kept.contains(loaner.id()))
        .flatMap(loaner ->
            names.getOrDefault(loaner.id(), List.of()).stream()
                .map(name -> new LostLoadout(name, loaner.shipType())))
        .sorted(LISTED)
        .toList();
  }
}
