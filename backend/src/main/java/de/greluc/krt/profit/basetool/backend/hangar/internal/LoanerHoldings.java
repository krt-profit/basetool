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
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.hangar.api.AccountMerge;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.EndedLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.NewLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.RegrantedLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerReconcile.MemberChange;
import de.greluc.krt.profit.basetool.backend.identity.api.HomeLocationPreference;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The loaner reconciler {@code LoanerHoldings} (REQ-HANGAR-036, ADR-0421): it keeps the members'
 * loaner rows equal to what their ships grant under the applied loaner matrix, inside the
 * transaction of the trigger. {@link LoanerPlanner} computes the difference; this applies it.
 *
 * <p>A new loaner is inserted against the unique index at the member's home location
 * (REQ-PATCH-033) or without one, not fitted, in the unit all its granting ships share, else the
 * member's only stampable unit, else none (REQ-ORG-004). A loaner no longer held is deleted through
 * {@link HangarShipRemoval}, which releases its mission units with the cause {@link
 * ShipLeaveCause#LOANER_ENDED}. Each member it changed gets one {@code HANGAR_LOANERS_RECONCILED}
 * under the trigger's actor, and every change is counted in {@code basetool_loaner_changes_total}.
 * A member who newly holds a loaner of a type they own possible former loaners of hears it once on
 * every trigger but the import, which lists them in its result ({@link
 * LoanerTrigger#hintsFormerLoaners()}).
 *
 * <p>Every loaner keeps the distinct types of its granting ships on its row; a reconcile that finds
 * them changed rewrites them, which brings the loaner into the exchange's loaner feed (REQ-XCH-058)
 * and refreshes the member's open hangar pages after the commit, as an added or removed loaner
 * does.
 *
 * <p>The caller holds the loaner locks ({@link LoanerLocks}): a member-side write the member's, a
 * catalogue trigger the loaner-grants lock exclusively.
 */
@Component
@RequiredArgsConstructor
class LoanerHoldings {

  private final LoanerPlanner planner;
  private final LoanerGrants grants;
  private final LoanerRowRepository rows;
  private final ShipRepository shipRepository;
  private final HangarShipRemoval shipRemoval;
  private final ShipLoadoutObserver shipLoadoutObserver;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final HomeLocationPreference homeLocations;
  private final UserRepository userRepository;
  private final OrgUnitStampingService orgUnitStampingService;
  private final AuditRecorder auditRecorder;
  private final LoanerMetrics metrics;
  private final FormerLoaners formerLoaners;
  private final HangarOwnLiveSync ownLiveSync;
  private final HangarUnitLiveSync unitLiveSync;
  private final Clock clock;

  /**
   * Brings the given members' loaners in line with their ships under the applied matrix.
   *
   * @param members the members a write changed ships of
   * @param trigger what made them reconcile
   * @return what changed
   */
  @NotNull
  LoanerReconcile reconcile(@NotNull Collection<UUID> members, @NotNull LoanerTrigger trigger) {
    return apply(planner.plan(members, grants), trigger, ships -> end(ships, trigger));
  }

  /**
   * Lists the loaners a reconcile would end once some of the members' ships are gone, without
   * writing.
   *
   * @param members the owners of the ships
   * @param leaving the ships that go
   * @return the ids of the loaner rows
   */
  @NotNull
  @Unmodifiable
  Set<UUID> endingWithout(@NotNull Collection<UUID> members, @NotNull Set<UUID> leaving) {
    return planner.planWithout(members, grants, leaving).removed().stream()
        .map(EndedLoaner::shipId)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Lists the loaners a reconcile would write once one of a member's ships is gone, without
   * writing: those it would end and those it would keep with other granting types.
   *
   * @param member the owner of the ship
   * @param leaving the ship that goes
   * @return the ids of the loaner rows
   */
  @NotNull
  @Unmodifiable
  Set<UUID> writtenWithout(@NotNull UUID member, @NotNull UUID leaving) {
    return planner.planWithout(List.of(member), grants, Set.of(leaving)).writtenRows();
  }

  /**
   * Brings every member's loaners in line whose loaners the applied matrix may change: those who
   * hold a loaner and those who hold a ship that grants one.
   *
   * @param trigger the catalogue trigger
   * @return what changed
   */
  @NotNull
  LoanerReconcile reconcileAffected(@NotNull LoanerTrigger trigger) {
    return reconcile(affectedMembers(), trigger);
  }

  /**
   * Brings the loaners in line of every member who holds a ship of one of the given types that is
   * no loaner: for a catalogue trigger, the types whose grants or concept mark it changed, since a
   * member's loaners follow only from the grants of their own ships' types.
   *
   * @param shipTypeIds the ship types; none reconciles nobody
   * @param trigger the catalogue trigger
   * @return what changed
   */
  @NotNull
  LoanerReconcile reconcileHoldersOf(
      @NotNull Collection<UUID> shipTypeIds, @NotNull LoanerTrigger trigger) {
    return reconcile(planner.ownersOf(shipTypeIds), trigger);
  }

  /**
   * Lists every member whose loaners the applied matrix concerns: those who hold a loaner and those
   * who hold a ship that grants one. No other member's loaners can differ from the grant rule.
   *
   * @return the member ids
   */
  @NotNull
  Set<UUID> affectedMembers() {
    return planner.affectedMembers(grants);
  }

  /**
   * Deletes the loaner rows a merge would leave a member twice (REQ-HANGAR-041): each leaves its
   * mission units with the cause {@link ShipLeaveCause#LOANER_ENDED}, is recorded against the
   * member whose row it was and counted, as every loaner the reconciler removes.
   *
   * @param duplicates the rows to delete, with the member whose row each is
   * @param trigger the merge
   * @return what changed
   */
  @NotNull
  LoanerReconcile dropDuplicates(
      @NotNull List<EndedLoaner> duplicates, @NotNull LoanerTrigger trigger) {
    return apply(
        new LoanerPlan(List.of(), duplicates, List.of()), trigger, ships -> end(ships, trigger));
  }

  /**
   * Deletes the source's loaner rows an account merge would leave the target twice
   * (REQ-HANGAR-041), as {@link #dropDuplicates(List, LoanerTrigger)} does with {@link
   * LoanerTrigger#ACCOUNT_MERGE}; a unit the source is responsible for addresses the gap notice to
   * the target, since the merge moves the unit responsibilities later.
   *
   * @param duplicates the source's rows to delete
   * @param merge the account merge
   * @return what changed
   */
  @NotNull
  LoanerReconcile dropDuplicates(
      @NotNull List<EndedLoaner> duplicates, @NotNull AccountMerge merge) {
    return apply(
        new LoanerPlan(List.of(), duplicates, List.of()),
        LoanerTrigger.ACCOUNT_MERGE,
        ships -> shipRemoval.remove(ships, ShipLeaveCause.LOANER_ENDED, merge));
  }

  /**
   * Deletes loaner rows a member no longer holds, releasing their mission units with the cause
   * {@link ShipLeaveCause#LOANER_ENDED}.
   *
   * @param ships the locked loaner rows
   * @param trigger what ended them
   * @return how many mission units they were detached from
   */
  private @NotNull RemovedShips end(@NotNull List<Ship> ships, @NotNull LoanerTrigger trigger) {
    return shipRemoval.remove(ships, ShipLeaveCause.LOANER_ENDED, trigger.lossNotice());
  }

  /**
   * Applies a plan. It locks every loaner row it writes and then their active marks, each at once
   * and in ascending id order, rewrites
   * the granting types of the kept loaners whose types changed, which brings each into the
   * exchange's loaner feed (REQ-XCH-058), then removes and adds loaners; every member whose loaners
   * it touched has their hangar pages refreshed after the commit.
   *
   * @param plan what to rewrite, add and remove
   * @param trigger what made the members reconcile
   * @param removal deletes one member's locked loaner rows the plan removes and returns how many
   *     mission units they were detached from
   * @return what changed on the members' loaners
   */
  @NotNull
  private LoanerReconcile apply(
      @NotNull LoanerPlan plan,
      @NotNull LoanerTrigger trigger,
      @NotNull Function<List<Ship>, RemovedShips> removal) {
    Set<UUID> written = plan.writtenRows();
    if (!written.isEmpty()) {
      shipRepository.lockIds(written);
      shipLoadoutObserver.holdMarks(written);
    }
    Set<UUID> regranted = new TreeSet<>();
    for (RegrantedLoaner loaner : plan.regranted()) {
      rows.rewriteGrantingTypes(loaner.shipId(), UuidArrayLiteral.of(loaner.grantingTypes()));
      regranted.add(loaner.member());
    }
    if (plan.isEmpty()) {
      regranted.forEach(ownLiveSync::shipsChanged);
      return LoanerReconcile.NONE;
    }
    Map<UUID, Set<UUID>> removedByMember = new HashMap<>();
    Map<UUID, RemovedShips> releasedByMember = new HashMap<>();
    remove(plan.removed(), removal, removedByMember, releasedByMember);
    Map<UUID, Set<UUID>> addedByMember = add(plan.added());
    Map<UUID, MemberChange> changes = new TreeMap<>();
    for (UUID member : plan.members()) {
      Set<UUID> added = addedByMember.getOrDefault(member, Set.of());
      Set<UUID> removed = removedByMember.getOrDefault(member, Set.of());
      if (added.isEmpty() && removed.isEmpty()) {
        continue;
      }
      RemovedShips released = releasedByMember.getOrDefault(member, RemovedShips.NONE);
      MemberChange change = new MemberChange(added, removed, released.detachedUnits());
      changes.put(member, change);
      record(member, change, released.loadouts(), trigger);
    }
    regranted.stream()
        .filter(member -> !changes.containsKey(member))
        .forEach(ownLiveSync::shipsChanged);
    metrics.count(
        trigger,
        changes.values().stream().mapToInt(change -> change.added().size()).sum(),
        changes.values().stream().mapToInt(change -> change.removed().size()).sum());
    if (trigger.hintsFormerLoaners()) {
      formerLoaners.tell(changes);
    }
    return new LoanerReconcile(changes);
  }

  /**
   * Deletes the loaner rows the members no longer hold, member by member, releasing their mission
   * units, which it locks for all members first.
   *
   * @param ended the rows to delete, locked
   * @param removal deletes one member's locked rows and returns how many units they were detached
   *     from
   * @param removedByMember collects the removed loaner types by member
   * @param releasedByMember collects by member what the loaners took along
   */
  private void remove(
      @NotNull List<EndedLoaner> ended,
      @NotNull Function<List<Ship>, RemovedShips> removal,
      @NotNull Map<UUID, Set<UUID>> removedByMember,
      @NotNull Map<UUID, RemovedShips> releasedByMember) {
    if (ended.isEmpty()) {
      return;
    }
    Map<UUID, UUID> memberByLoaner =
        ended.stream().collect(Collectors.toMap(EndedLoaner::shipId, EndedLoaner::member));
    Map<UUID, List<Ship>> byMember =
        shipRepository.lockAllByIdOrderById(memberByLoaner.keySet()).stream()
            .collect(
                Collectors.groupingBy(
                    ship -> Objects.requireNonNull(memberByLoaner.get(ship.getId())),
                    TreeMap::new,
                    Collectors.toList()));
    shipLeavesMissionsObserver.lockUnitsOf(memberByLoaner.keySet());
    byMember.forEach((member, ships) -> {
      releasedByMember.put(member, removal.apply(ships));
      removedByMember.put(
          member,
          ships.stream().map(ship -> ship.getShipType().getId()).collect(Collectors.toSet()));
    });
  }

  /**
   * Inserts the loaners the members newly hold.
   *
   * @param loaners the new loaners
   * @return the inserted loaner types by member
   */
  @NotNull
  private Map<UUID, Set<UUID>> add(@NotNull List<NewLoaner> loaners) {
    if (loaners.isEmpty()) {
      return new HashMap<>();
    }
    Set<UUID> members = loaners.stream().map(NewLoaner::member).collect(Collectors.toSet());
    Map<UUID, UUID> home = homeLocations.homeLocationsOf(members);
    Map<UUID, OnlyUnit> onlyUnits = new HashMap<>();
    Map<UUID, Set<UUID>> added = new HashMap<>();
    Set<UUID> units = new HashSet<>();
    for (NewLoaner loaner : loaners) {
      UUID unit =
          loaner.shared()
              ? loaner.sharedUnit()
              : onlyUnits.computeIfAbsent(loaner.member(), this::onlyStampableUnit).id();
      int inserted =
          rows.insertLoaner(
              UUID.randomUUID(),
              loaner.member(),
              loaner.loanerTypeId(),
              home.get(loaner.member()),
              unit,
              UuidArrayLiteral.of(loaner.grantingTypes()),
              clock.instant());
      if (inserted > 0) {
        added.computeIfAbsent(loaner.member(), _ -> new HashSet<>()).add(loaner.loanerTypeId());
        if (unit != null) {
          units.add(unit);
        }
      }
    }
    unitLiveSync.unitsChanged(new ArrayList<>(units));
    return added;
  }

  /**
   * Reads the member's only stampable unit (REQ-ORG-004).
   *
   * @param member the member a new loaner is inserted for
   * @return the unit, or none when the member has none or several
   */
  @NotNull
  private OnlyUnit onlyStampableUnit(@NotNull UUID member) {
    OrgUnit unit =
        userRepository
            .findPlainById(member)
            .map(orgUnitStampingService::resolveOrgUnitForClientCreate)
            .orElse(null);
    return new OnlyUnit(unit == null ? null : unit.getId());
  }

  /**
   * Records what changed on one member's loaners and refreshes their open hangar pages after the
   * commit.
   *
   * @param member the member whose loaners changed
   * @param change what changed
   * @param trigger what made the member reconcile
   */
  private void record(
      @NotNull UUID member,
      @NotNull MemberChange change,
      @NotNull ShipLoadoutCount loadouts,
      @NotNull LoanerTrigger trigger) {
    auditRecorder.record(
        HangarAuditEventType.HANGAR_LOANERS_RECONCILED,
        null,
        null,
        member,
        LoadoutAuditMarks.of(
            loadouts,
            AuditDetails.of("trigger", trigger.name())
                .with("added", ids(change.added()))
                .with("removed", ids(change.removed()))
                .with("detachedUnits", change.detachedUnits())));
    ownLiveSync.shipsChanged(member);
  }

  /**
   * Joins ship type ids in a stable order.
   *
   * @param shipTypeIds the ids
   * @return the ids, sorted and comma-separated, empty for none
   */
  @NotNull
  private static String ids(@NotNull Set<UUID> shipTypeIds) {
    return shipTypeIds.stream().map(UUID::toString).sorted().collect(Collectors.joining(","));
  }

  /**
   * A member's only stampable unit, looked up once per reconcile.
   *
   * @param id the unit, or {@code null} for none
   */
  private record OnlyUnit(@Nullable UUID id) {}
}
