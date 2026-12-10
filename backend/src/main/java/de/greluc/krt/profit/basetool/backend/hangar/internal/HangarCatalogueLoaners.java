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

import de.greluc.krt.profit.basetool.backend.admin.api.events.HangarNotices;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantsObserver;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerReconcile.MemberChange;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hangar's side of a catalogue trigger (REQ-HANGAR-030, REQ-HANGAR-036): it reconciles the
 * owners of the types the trigger regranted or whose concept mark it moved, and nobody when there
 * is none, or for a ship-type merge every member whose loaners the applied matrix concerns
 * (ADR-0421 amendment 3), then tells each member the trigger touched once, with one {@code
 * HANGAR_CHANGED_BY_CATALOGUE} naming their types now concept ships or flight ready and the loaners
 * they newly hold or no longer hold, and refreshes their hangar pages after the commit. The trigger
 * holds the loaner-grants lock exclusively, so no member-side write reconciles meanwhile.
 */
@Component
@RequiredArgsConstructor
public class HangarCatalogueLoaners implements LoanerGrantsObserver {

  private final LoanerHoldings holdings;
  private final ShipRepository shipRepository;
  private final ShipTypeRepository shipTypeRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;
  private final HangarOwnLiveSync ownLiveSync;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoanerGrantOutcome loanerGrantsChanged(
      @NotNull LoanerGrantTrigger trigger,
      @NotNull List<ShipTypeStatusChange> changes,
      @NotNull Set<UUID> regranted) {
    Map<UUID, Notice> notices = new TreeMap<>();
    for (ShipTypeStatusChange change : changes) {
      boolean conceptShip = change.becameConceptShip();
      if (conceptShip || change.becameFlightReady()) {
        noteMovedType(change.shipTypeId(), conceptShip, notices);
      }
    }
    LoanerReconcile reconciled = reconcile(trigger, changes, regranted);
    Map<UUID, String> names = names(reconciled.byMember().values());
    reconciled
        .byMember()
        .forEach((member, change) ->
            notices.computeIfAbsent(member, _ -> new Notice()).addLoaners(change, names));
    tell(notices);
    return reconciled.outcome();
  }

  /**
   * Reconciles the members whose loaners the trigger can have changed: the owners of the types it
   * regranted or whose concept mark it moved, which a trigger without a known start cannot list
   * among the regranted; a trigger that moves ships between types, every member the matrix
   * concerns.
   *
   * @param trigger the catalogue trigger
   * @param changes the status changes it moved
   * @param regranted the concept types it regranted
   * @return what changed
   */
  @NotNull
  private LoanerReconcile reconcile(
      @NotNull LoanerGrantTrigger trigger,
      @NotNull List<ShipTypeStatusChange> changes,
      @NotNull Set<UUID> regranted) {
    LoanerTrigger reconcileTrigger = LoanerTrigger.of(trigger);
    if (trigger.retypesShips()) {
      return holdings.reconcileAffected(reconcileTrigger);
    }
    Set<UUID> types = new HashSet<>(regranted);
    changes.forEach(change -> types.add(change.shipTypeId()));
    return holdings.reconcileHoldersOf(types, reconcileTrigger);
  }

  /**
   * Notes a moved type for every member holding a ship of it that is no loaner.
   *
   * @param shipTypeId the type
   * @param conceptShip {@code true} when it became a concept ship, {@code false} when flight ready
   * @param notices the notices by member
   */
  private void noteMovedType(
      @NotNull UUID shipTypeId, boolean conceptShip, @NotNull Map<UUID, Notice> notices) {
    List<Ship> ships =
        shipRepository.findAllByShipTypeId(shipTypeId).stream()
            .filter(ship -> !ship.isLoaner())
            .toList();
    if (ships.isEmpty()) {
      return;
    }
    String typeName = ships.getFirst().getShipType().getName();
    for (Ship ship : ships) {
      notices
          .computeIfAbsent(ship.getOwner().getId(), _ -> new Notice())
          .addType(typeName, conceptShip);
    }
  }

  /**
   * Reads the names of the loaner types a reconcile added or removed, in one query.
   *
   * @param changes the members' changes
   * @return the name by ship type id
   */
  @NotNull
  private Map<UUID, String> names(@NotNull Collection<MemberChange> changes) {
    Collection<UUID> ids = new HashSet<>();
    changes.forEach(change -> {
      ids.addAll(change.added());
      ids.addAll(change.removed());
    });
    if (ids.isEmpty()) {
      return Map.of();
    }
    return shipTypeRepository.findAllById(ids).stream()
        .collect(Collectors.toMap(ShipType::getId, ShipType::getName));
  }

  /**
   * Tells each member once and refreshes their hangar pages after the commit.
   *
   * @param notices the notices by member
   */
  private void tell(@NotNull Map<UUID, Notice> notices) {
    if (notices.isEmpty()) {
      return;
    }
    ActorRef actor = userService.currentActor();
    notices.forEach((member, notice) -> {
      ownLiveSync.shipsChanged(member);
      eventPublisher.publishEvent(
          HangarNotices.hangarChangedByCatalogue(
              member,
              notice.conceptShips,
              notice.flightReady,
              notice.loanersAdded,
              notice.loanersRemoved,
              actor));
    });
  }

  /** What one trigger changed in one member's hangar, each list of names in name order. */
  private static final class Notice {

    /** The member's types that became concept ships. */
    private final NavigableSet<String> conceptShips = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** The member's types that became flight ready. */
    private final NavigableSet<String> flightReady = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** The loaner types the member newly holds. */
    private final NavigableSet<String> loanersAdded = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** The loaner types the member no longer holds. */
    private final NavigableSet<String> loanersRemoved =
        new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /**
     * Notes a moved type the member holds.
     *
     * @param typeName the type's name
     * @param conceptShip {@code true} when it became a concept ship, {@code false} when flight
     *     ready
     */
    void addType(@NotNull String typeName, boolean conceptShip) {
      (conceptShip ? conceptShips : flightReady).add(typeName);
    }

    /**
     * Notes the loaners a reconcile changed for the member.
     *
     * @param change the member's change
     * @param names the name by ship type id
     */
    void addLoaners(@NotNull MemberChange change, @NotNull Map<UUID, String> names) {
      Function<UUID, String> name = id -> names.getOrDefault(id, id.toString());
      change.added().stream().map(name).forEach(loanersAdded::add);
      change.removed().stream().map(name).forEach(loanersRemoved::add);
    }
  }
}
