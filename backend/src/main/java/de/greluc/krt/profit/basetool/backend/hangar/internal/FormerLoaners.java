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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerReconcile.MemberChange;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository.FormerLoaner;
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
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * The possible former loaners of a member (REQ-HANGAR-015, REQ-HANGAR-043): own ships an import
 * locked to {@code PLEDGE} that carry no pledge id, of a loaner type, which an earlier import most
 * likely created from a loaner entry. Nothing deletes them; the import lists them in its result
 * dialog, and every other reconcile that gives a member such a loaner type tells the member once.
 */
@Component
@RequiredArgsConstructor
class FormerLoaners {

  private final LoanerRowRepository rows;
  private final ShipTypeRepository shipTypeRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;

  /**
   * Picks the possible former loaners among ships an import left unexplained.
   *
   * @param member the importing member
   * @param loanerTypeIds the possible loaner types the upload set aside and the loaner types the
   *     import's reconcile added
   * @param unexplained the member's ships no entry of the upload matched
   * @return those of the ships that are possible former loaners of one of the types
   */
  @NotNull
  @Unmodifiable
  List<Ship> amongUnexplained(
      @NotNull UUID member,
      @NotNull Collection<UUID> loanerTypeIds,
      @NotNull Collection<Ship> unexplained) {
    if (loanerTypeIds.isEmpty() || unexplained.isEmpty()) {
      return List.of();
    }
    Set<UUID> candidates =
        rows.findFormerLoaners(List.of(member), loanerTypeIds).stream()
            .map(FormerLoaner::shipId)
            .collect(Collectors.toSet());
    return unexplained.stream().filter(ship -> candidates.contains(ship.getId())).toList();
  }

  /**
   * Tells each member a reconcile gave loaners of types they own possible former loaners of, once,
   * naming those types (REQ-HANGAR-043).
   *
   * @param changes what the reconcile changed, by member
   */
  void tell(@NotNull Map<UUID, MemberChange> changes) {
    Map<UUID, Set<UUID>> addedByMember = new TreeMap<>();
    Set<UUID> added = new HashSet<>();
    changes.forEach((member, change) -> {
      if (!change.added().isEmpty()) {
        addedByMember.put(member, change.added());
        added.addAll(change.added());
      }
    });
    if (added.isEmpty()) {
      return;
    }
    Map<UUID, Set<UUID>> typesByMember = new TreeMap<>();
    for (FormerLoaner ship : rows.findFormerLoaners(addedByMember.keySet(), added)) {
      if (addedByMember.getOrDefault(ship.ownerId(), Set.of()).contains(ship.shipTypeId())) {
        typesByMember.computeIfAbsent(ship.ownerId(), _ -> new HashSet<>()).add(ship.shipTypeId());
      }
    }
    if (typesByMember.isEmpty()) {
      return;
    }
    Map<UUID, String> names = names(typesByMember.values());
    ActorRef actor = userService.currentActor();
    typesByMember.forEach((member, types) -> {
      NavigableSet<String> typeNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
      types.forEach(type -> typeNames.add(names.getOrDefault(type, type.toString())));
      eventPublisher.publishEvent(HangarNotices.possibleFormerLoaners(member, typeNames, actor));
    });
  }

  /**
   * Reads the names of the given loaner types in one query.
   *
   * @param types the types, by member
   * @return the name by ship type id
   */
  @NotNull
  private Map<UUID, String> names(@NotNull Collection<Set<UUID>> types) {
    Set<UUID> ids = new HashSet<>();
    types.forEach(ids::addAll);
    return shipTypeRepository.findAllById(ids).stream()
        .collect(Collectors.toMap(ShipType::getId, ShipType::getName));
  }
}
