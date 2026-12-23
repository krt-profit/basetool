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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.EndedLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.NewLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.RegrantedLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository.HeldShip;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository.LoanerRow;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Computes the loaners members hold and compares them with their loaner rows (REQ-HANGAR-034,
 * REQ-HANGAR-036): a member holds a loaner of type L when one of their own ships has a type that
 * grants L, at most one of each type however many ships grant it, beside an own ship of type L, and
 * never through a loaner. It also names each loaner's distinct granting types and the kept loaners
 * whose stored granting types differ from them. It reads and never writes, so the reconciler and
 * the dry run share it.
 */
@Component
@RequiredArgsConstructor
class LoanerPlanner {

  private final LoanerRowRepository rows;

  /**
   * Lists the members whose loaners a reading of the matrix may change: those holding a loaner and
   * those holding a ship of a type that grants one under it.
   *
   * @param grants the reading
   * @return the member ids
   */
  @NotNull
  Set<UUID> affectedMembers(@NotNull LoanerGrants grants) {
    Set<UUID> members = new HashSet<>(rows.findLoanerOwners());
    Set<UUID> granting =
        grants.grantedBy(rows.findHeldShipTypeIds()).stream()
            .map(LoanerPair::shipTypeId)
            .collect(Collectors.toSet());
    if (!granting.isEmpty()) {
      members.addAll(rows.findOwnersOfShipTypes(granting));
    }
    return members;
  }

  /**
   * Lists the members who hold a ship of one of the given types that is no loaner.
   *
   * @param shipTypeIds the ship types
   * @return the member ids, empty for no type
   */
  @NotNull
  Set<UUID> ownersOf(@NotNull Collection<UUID> shipTypeIds) {
    return shipTypeIds.isEmpty() ? Set.of() : Set.copyOf(rows.findOwnersOfShipTypes(shipTypeIds));
  }

  /**
   * Compares the loaners the members' ships grant under a reading with the loaners they hold.
   *
   * @param members the members whose loaners are compared
   * @param grants the reading
   * @return what a reconcile adds and removes, and the kept loaners whose granting types changed
   */
  @NotNull
  LoanerPlan plan(@NotNull Collection<UUID> members, @NotNull LoanerGrants grants) {
    return planWithout(members, grants, Set.of());
  }

  /**
   * Compares the loaners the members' ships would grant once some of these ships are gone with the
   * loaners they hold.
   *
   * @param members the members whose loaners are compared
   * @param grants the reading
   * @param leaving the ships that go, which grant nothing
   * @return what a reconcile would add and remove then, and the kept loaners whose granting types
   *     would change
   */
  @NotNull
  LoanerPlan planWithout(
      @NotNull Collection<UUID> members, @NotNull LoanerGrants grants, @NotNull Set<UUID> leaving) {
    if (members.isEmpty()) {
      return LoanerPlan.NONE;
    }
    List<HeldShip> held =
        rows.findHeldShips(members).stream()
            .filter(ship -> !leaving.contains(ship.shipId()))
            .toList();
    Map<UUID, Set<UUID>> loanersByGrantingType = new HashMap<>();
    if (!held.isEmpty()) {
      Set<UUID> types = held.stream().map(HeldShip::shipTypeId).collect(Collectors.toSet());
      grants
          .grantedBy(types)
          .forEach(pair ->
              loanersByGrantingType
                  .computeIfAbsent(pair.shipTypeId(), _ -> new HashSet<>())
                  .add(pair.loanerTypeId()));
    }
    Map<MemberLoaner, Granting> wanted = new TreeMap<>(MemberLoaner.ORDER);
    for (HeldShip ship : held) {
      for (UUID loaner : loanersByGrantingType.getOrDefault(ship.shipTypeId(), Set.of())) {
        wanted
            .computeIfAbsent(new MemberLoaner(ship.ownerId(), loaner), _ -> new Granting())
            .add(ship);
      }
    }
    List<EndedLoaner> removed = new ArrayList<>();
    List<RegrantedLoaner> regranted = new ArrayList<>();
    for (LoanerRow row : rows.findLoanerRows(members)) {
      Granting granting = wanted.remove(new MemberLoaner(row.ownerId(), row.shipTypeId()));
      if (granting == null) {
        removed.add(new EndedLoaner(row.shipId(), row.ownerId(), row.shipTypeId()));
      } else if (!granting.types.equals(stored(row))) {
        regranted.add(
            new RegrantedLoaner(row.shipId(), row.ownerId(), List.copyOf(granting.types)));
      }
    }
    removed.sort(Comparator.comparing(EndedLoaner::shipId));
    regranted.sort(Comparator.comparing(RegrantedLoaner::shipId));
    List<NewLoaner> added = new ArrayList<>(wanted.size());
    wanted.forEach((key, granting) ->
        added.add(
            new NewLoaner(
                key.member(),
                key.loanerTypeId(),
                granting.unit,
                granting.shared,
                List.copyOf(granting.types))));
    return new LoanerPlan(added, removed, regranted);
  }

  /**
   * Reads the granting types stored on a loaner row as a set, so their order never counts.
   *
   * @param row the loaner row
   * @return the stored granting types, empty when none are stored
   */
  private static @NotNull Set<UUID> stored(@NotNull LoanerRow row) {
    return row.grantingTypes() == null ? Set.of() : new TreeSet<>(row.grantingTypes());
  }

  /**
   * A member and a loaner type.
   *
   * @param member the member holding or granted the loaner
   * @param loanerTypeId the loaner type
   */
  private record MemberLoaner(@NotNull UUID member, @NotNull UUID loanerTypeId) {

    /** Member first, then type, so a plan lists its new loaners in a stable order. */
    static final Comparator<MemberLoaner> ORDER =
        Comparator.comparing(MemberLoaner::member).thenComparing(MemberLoaner::loanerTypeId);
  }

  /**
   * What a loaner takes from its granting ships: the distinct granting types, and the unit a new
   * loaner is preset to, theirs when they all share one.
   */
  private static final class Granting {

    /** The distinct types of the granting ships, in ascending order. */
    private final SortedSet<UUID> types = new TreeSet<>();

    /** The unit of the first granting ship, {@code null} for none. */
    private @Nullable UUID unit;

    /** Whether a granting ship has been seen. */
    private boolean seen;

    /** Whether every granting ship seen so far has the same unit, or none. */
    private boolean shared = true;

    /**
     * Notes one granting ship.
     *
     * @param ship the ship, with its type and unit
     */
    void add(@NotNull HeldShip ship) {
      types.add(ship.shipTypeId());
      if (!seen) {
        seen = true;
        unit = ship.orgUnitId();
      } else if (!Objects.equals(unit, ship.orgUnitId())) {
        shared = false;
      }
    }
  }
}
