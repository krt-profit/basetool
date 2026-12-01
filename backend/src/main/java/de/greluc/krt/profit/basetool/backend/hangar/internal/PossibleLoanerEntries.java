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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.hangar.internal.FleetExportParser.FleetImportEntry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Sets aside the possible loaners of an upload whose format lists loaners as ships
 * (REQ-HANGAR-015): of each possible loaner type the upload lists, one entry, preferably one
 * without a name of its own, since a loaner carries none. A possible loaner type is the loaner type
 * of a resolved pair of the applied matrix whose ship type the upload lists ({@code
 * PossibleLoanerTypes}). A type the member chose to import as an own ship sets nothing aside.
 */
final class PossibleLoanerEntries {

  private PossibleLoanerEntries() {}

  /**
   * Sets aside at most one entry of each possible loaner type.
   *
   * @param entriesByShipType the resolved entries of the upload by ship type, in upload order
   * @param pairs the resolved pairs of the applied matrix whose ship type the upload lists
   * @param importAsOwned the possible loaner types the member chose to import as own ships; other
   *     ids are ignored
   * @return the entries left to match and create, and the possible loaners
   */
  @NotNull
  static SetAside setAside(
      @NotNull Map<UUID, List<FleetImportEntry>> entriesByShipType,
      @NotNull Collection<LoanerPair> pairs,
      @NotNull Collection<UUID> importAsOwned) {
    Map<UUID, Set<UUID>> grantingByLoaner = new LinkedHashMap<>();
    for (LoanerPair pair : pairs) {
      if (entriesByShipType.containsKey(pair.loanerTypeId())) {
        grantingByLoaner
            .computeIfAbsent(pair.loanerTypeId(), _ -> new HashSet<>())
            .add(pair.shipTypeId());
      }
    }
    Map<UUID, List<FleetImportEntry>> remaining = new LinkedHashMap<>(entriesByShipType);
    Map<UUID, Set<UUID>> setAside = new LinkedHashMap<>();
    Set<UUID> owned = new HashSet<>();
    grantingByLoaner.forEach((loanerTypeId, granting) -> {
      if (importAsOwned.contains(loanerTypeId)) {
        owned.add(loanerTypeId);
        return;
      }
      List<FleetImportEntry> left = new ArrayList<>(remaining.get(loanerTypeId));
      left.remove(unnamedFirst(left));
      remaining.put(loanerTypeId, left);
      setAside.put(loanerTypeId, granting);
    });
    return new SetAside(remaining, setAside, owned);
  }

  /**
   * Leaves an upload as it is, for a format that lists no loaners as ships.
   *
   * @param entriesByShipType the resolved entries of the upload by ship type
   * @return the entries unchanged, with no possible loaner
   */
  @NotNull
  static SetAside none(@NotNull Map<UUID, List<FleetImportEntry>> entriesByShipType) {
    return new SetAside(entriesByShipType, Map.of(), Set.of());
  }

  /**
   * Picks the entry a possible loaner stands for.
   *
   * @param entries the entries of one type, not empty
   * @return the first entry without a name of its own, else the first entry
   */
  @NotNull
  private static FleetImportEntry unnamedFirst(@NotNull List<FleetImportEntry> entries) {
    return entries.stream()
        .filter(entry -> entry.individualName() == null)
        .findFirst()
        .orElse(entries.getFirst());
  }

  /**
   * An upload after its possible loaners are set aside.
   *
   * @param remaining the entries left to match and create, by ship type in upload order, each list
   *     in upload order
   * @param possibleLoaners the possible loaner types set aside, each with the upload's ship types
   *     whose matrix row names it
   * @param importedAsOwned the possible loaner types the member chose to import as own ships
   */
  record SetAside(
      @NotNull @Unmodifiable Map<UUID, List<FleetImportEntry>> remaining,
      @NotNull @Unmodifiable Map<UUID, Set<UUID>> possibleLoaners,
      @NotNull @Unmodifiable Set<UUID> importedAsOwned) {

    /**
     * Copies the collections so the result stays immutable; {@code remaining} keeps its order in a
     * copy no one else holds.
     *
     * @param remaining the entries left to match and create
     * @param possibleLoaners the possible loaner types set aside
     * @param importedAsOwned the possible loaner types imported as own ships
     */
    SetAside {
      remaining = Collections.unmodifiableMap(new LinkedHashMap<>(remaining));
      possibleLoaners = Map.copyOf(possibleLoaners);
      importedAsOwned = Set.copyOf(importedAsOwned);
    }
  }
}
