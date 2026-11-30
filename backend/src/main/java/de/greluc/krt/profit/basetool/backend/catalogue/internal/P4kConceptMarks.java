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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkRecorder.MovedMark;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Makes a P4K write of ship-type GUIDs a catalogue trigger (REQ-P4K-081, REQ-HANGAR-036): a GUID
 * arriving on a ship type the loaner matrix marks makes it flight ready, one leaving makes it a
 * concept ship again, and a GUID decides whether a type may be lent. Before the write's first
 * ship-type write this takes the loaner-grants lock and notes which types hold a GUID; at its end it
 * hands every type whose concept mark the GUIDs moved to the status observers as {@link
 * ConceptMarkCause#P4K} and the trigger to the loaner observers ({@link CatalogueTriggerEffects}).
 *
 * <p>The lock comes before every ship-type write, the order of every catalogue trigger, so a
 * concept-ship override, which takes the lock and then writes a ship type, never waits for a row
 * the write holds while the write waits for the lock; the members' hangar writes wait for the whole
 * write.
 */
@Component
@RequiredArgsConstructor
class P4kConceptMarks {

  private final ShipTypeRepository shipTypes;
  private final CatalogueTriggerEffects triggerEffects;
  private final EntityManager entityManager;

  /**
   * Takes the loaner-grants lock and notes which ship types hold a P4K GUID, before the P4K write's
   * first ship-type write.
   *
   * @return the ids of the types holding one
   */
  @NotNull
  GuidHolders before() {
    shipTypes.lockLoanerGrants();
    return new GuidHolders(Set.copyOf(shipTypes.findIdsWithP4kUuid()));
  }

  /**
   * Settles a P4K write at its end, under the loaner-grants lock {@link #before()} took: finds the
   * types whose concept mark the GUIDs moved and hands the trigger on.
   *
   * @param before the types that held a GUID before the write
   * @return what the write did to the members' loaners
   */
  @NotNull
  LoanerGrantOutcome settle(@NotNull GuidHolders before) {
    entityManager.flush();
    Set<UUID> now = Set.copyOf(shipTypes.findIdsWithP4kUuid());
    Set<UUID> flipped = new HashSet<>(now);
    flipped.removeAll(before.ids());
    before.ids().stream().filter(id -> !now.contains(id)).forEach(flipped::add);
    List<MovedMark> moved = new ArrayList<>();
    for (ShipType shipType : shipTypes.findAllById(flipped)) {
      entityManager.refresh(shipType);
      ShipTypeStatus from = statusWithGuid(shipType, before.ids().contains(shipType.getId()));
      if (from.isConceptShip() != ConceptShips.isConceptShip(shipType)) {
        moved.add(new MovedMark(shipType, from));
      }
    }
    moved.sort(
        Comparator.comparing(mark -> mark.shipType().getName(), String.CASE_INSENSITIVE_ORDER));
    return triggerEffects.settle(LoanerGrantTrigger.CONCEPT_MARK, ConceptMarkCause.P4K, moved);
  }

  /**
   * Returns the status a ship type had while it held a GUID or not, its override and matrix mark as
   * they stand.
   *
   * @param shipType the ship type, read fresh
   * @param heldGuid whether it held a GUID
   * @return its status then
   */
  @NotNull
  private static ShipTypeStatus statusWithGuid(@NotNull ShipType shipType, boolean heldGuid) {
    boolean concept =
        shipType.getConceptOverride().resolve(shipType.isLoanerMatrixGrants() && !heldGuid);
    if (concept) {
      return ShipTypeStatus.CONCEPT_SHIP;
    }
    return heldGuid ? ShipTypeStatus.FLIGHT_READY : ShipTypeStatus.NOT_IN_GAME;
  }

  /**
   * The ship types that held a P4K GUID before a write.
   *
   * @param ids their ids
   */
  record GuidHolders(@NotNull @Unmodifiable Set<UUID> ids) {

    /**
     * Copies the ids so the note stays immutable.
     *
     * @param ids their ids
     */
    GuidHolders {
      ids = Set.copyOf(ids);
    }
  }
}
