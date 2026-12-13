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
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Makes a P4K write of ship-type GUIDs and pledge-dataset marks a catalogue trigger (REQ-P4K-081,
 * REQ-P4K-087, REQ-HANGAR-036): a GUID arriving on a ship type the loaner matrix marks makes it
 * flight ready, one leaving makes it a concept ship again, the pledge dataset listing a type or no
 * longer listing it moves its mark, and a GUID decides whether a type may be lent. Every type whose
 * concept mark the GUIDs moved goes to the status observers as {@link ConceptMarkCause#P4K}, and
 * the trigger to the loaner observers ({@link CatalogueTriggerEffects}).
 *
 * <p>A review resolution that attaches a GUID settles in its own transaction: {@link #before()}
 * takes the loaner-grants lock before its first ship-type write and {@link #settle} settles at its
 * end. An APPLY takes no lock for this: it notes the GUID holders and listed types at its start
 * ({@link #holders()}) and the moved marks at its end ({@link #notePending}), and after its commit
 * a follow-up takes the lock and settles them ({@link #settlePending()}, {@link
 * P4kLoanerSettlement}), so the members' hangar writes never wait for the APPLY.
 */
@Component
@RequiredArgsConstructor
class P4kConceptMarks {

  private final ShipTypeRepository shipTypes;
  private final LoanerGrantsLock grantsLock;
  private final CatalogueTriggerEffects triggerEffects;
  private final P4kPendingConceptMarkRepository pending;
  private final EntityManager entityManager;

  /**
   * Takes the loaner-grants lock and notes which ship types hold a P4K GUID or a pledge mark,
   * before a review resolution's first ship-type write.
   *
   * @return the types holding each
   */
  @NotNull
  MarkHolders before() {
    grantsLock.lock();
    return holders();
  }

  /**
   * Notes which ship types hold a P4K GUID or a pledge mark, without a lock: the start of an APPLY.
   *
   * @return the types holding each
   */
  @NotNull
  MarkHolders holders() {
    return new MarkHolders(
        Set.copyOf(shipTypes.findIdsWithP4kUuid()),
        Set.copyOf(shipTypes.findIdsWithRsiPledgeListed()));
  }

  /**
   * Settles a review resolution at its end, under the loaner-grants lock {@link #before()} took:
   * finds the types whose concept mark the write moved and hands the trigger on.
   *
   * @param before the types that held a GUID or a pledge mark before the write
   * @return what the write did to the members' loaners
   */
  @NotNull
  LoanerGrantOutcome settle(@NotNull MarkHolders before) {
    return triggerEffects.settle(
        LoanerGrantTrigger.CONCEPT_MARK, ConceptMarkCause.P4K, moved(flippedSince(before)));
  }

  /**
   * Notes at the end of an APPLY every type whose concept mark the APPLY's GUIDs and pledge marks
   * moved, for the follow-up after its commit. A type already pending keeps the state before the
   * earlier APPLY.
   *
   * @param before the types that held a GUID or a pledge mark at the APPLY's start
   * @param runId the APPLY's run
   * @param now the APPLY's time
   * @return how many types the APPLY noted
   */
  int notePending(@NotNull MarkHolders before, @NotNull UUID runId, @NotNull Instant now) {
    int noted = 0;
    for (MovedMark mark : moved(flippedSince(before))) {
      UUID id = mark.shipType().getId();
      Held held = before.of(id);
      noted += pending.note(id, held.guid(), held.pledgeMark(), runId, now);
    }
    return noted;
  }

  /**
   * Settles every pending mark under the loaner-grants lock the caller took: compares each type's
   * mark with the one it had before the earliest unsettled APPLY, as the type stands now, removes
   * the pending marks and hands the trigger on, which reconciles every affected member also when no
   * mark moved, since the APPLY's GUIDs may have changed which types are lent.
   *
   * @return what the settlement moved and did to the members' loaners
   */
  @NotNull
  Settled settlePending() {
    List<P4kPendingConceptMark> marks = pending.findAllNewestFirst();
    Map<UUID, Held> heldBefore = new HashMap<>();
    marks.forEach(mark ->
        heldBefore.put(
            mark.getShipTypeId(), new Held(mark.isHeldP4kGuid(), mark.isHeldPledgeMark())));
    List<MovedMark> moved = moved(heldBefore);
    if (!heldBefore.isEmpty()) {
      pending.deleteSettled(heldBefore.keySet());
    }
    LoanerGrantOutcome loaners =
        triggerEffects.settle(LoanerGrantTrigger.CONCEPT_MARK, ConceptMarkCause.P4K, moved);
    return new Settled(moved.size(), loaners, marks.isEmpty() ? null : marks.getFirst().getRunId());
  }

  /**
   * Finds the types whose GUID or pledge mark a write gave or took, each with what it held before.
   *
   * @param before the types that held a GUID or a pledge mark before the write
   * @return what each flipped type held before, by type
   */
  @NotNull
  private Map<UUID, Held> flippedSince(@NotNull MarkHolders before) {
    entityManager.flush();
    MarkHolders now = holders();
    Map<UUID, Held> flipped = new HashMap<>();
    for (UUID id : before.differences(now)) {
      flipped.put(id, before.of(id));
    }
    return flipped;
  }

  /**
   * Picks the types whose concept mark differs from the one they had with their earlier GUID and
   * pledge mark, read fresh, in name order.
   *
   * @param heldBefore what each type held before, by type
   * @return the moved marks
   */
  @NotNull
  private List<MovedMark> moved(@NotNull Map<UUID, Held> heldBefore) {
    List<MovedMark> moved = new ArrayList<>();
    for (ShipType shipType : shipTypes.findAllById(heldBefore.keySet())) {
      entityManager.refresh(shipType);
      ShipTypeStatus from =
          statusBefore(shipType, heldBefore.getOrDefault(shipType.getId(), Held.NONE));
      if (from.isConceptShip() != ConceptShips.isConceptShip(shipType)) {
        moved.add(new MovedMark(shipType, from));
      }
    }
    moved.sort(
        Comparator.comparing(mark -> mark.shipType().getName(), String.CASE_INSENSITIVE_ORDER));
    return moved;
  }

  /**
   * Returns the status a ship type had with what it held before, its override, matrix mark and
   * production stage as they stand.
   *
   * @param shipType the ship type, read fresh
   * @param held what it held before
   * @return its status then
   */
  @NotNull
  private static ShipTypeStatus statusBefore(@NotNull ShipType shipType, @NotNull Held held) {
    boolean concept =
        shipType
            .getConceptOverride()
            .resolve(
                ConceptShips.markOf(
                    shipType.isLoanerMatrixGrants(), held.guid(), held.pledgeMark()));
    if (concept) {
      return ConceptShips.conceptStatus(held.pledgeMark(), shipType.getRsiProductionStatus());
    }
    return held.guid() ? ShipTypeStatus.FLIGHT_READY : ShipTypeStatus.NOT_IN_GAME;
  }

  /**
   * The ship types that held a P4K GUID or a pledge mark before a write.
   *
   * @param guids the types holding a P4K GUID
   * @param pledgeMarks the types the pledge dataset listed
   */
  record MarkHolders(
      @NotNull @Unmodifiable Set<UUID> guids, @NotNull @Unmodifiable Set<UUID> pledgeMarks) {

    /**
     * Copies the ids so the note stays immutable.
     *
     * @param guids the types holding a P4K GUID
     * @param pledgeMarks the types the pledge dataset listed
     */
    MarkHolders {
      guids = Set.copyOf(guids);
      pledgeMarks = Set.copyOf(pledgeMarks);
    }

    /**
     * Returns what one type held.
     *
     * @param id the type
     * @return its GUID and pledge mark
     */
    @NotNull
    Held of(@NotNull UUID id) {
      return new Held(guids.contains(id), pledgeMarks.contains(id));
    }

    /**
     * Returns the types whose GUID or pledge mark differs between this note and a later one.
     *
     * @param later the later note
     * @return the ids of the flipped types
     */
    @NotNull
    Set<UUID> differences(@NotNull MarkHolders later) {
      Set<UUID> flipped = new HashSet<>();
      symmetricDifference(guids, later.guids(), flipped);
      symmetricDifference(pledgeMarks, later.pledgeMarks(), flipped);
      return flipped;
    }

    /**
     * Adds the members of exactly one of two sets.
     *
     * @param first one set
     * @param second the other
     * @param into receives the members
     */
    private static void symmetricDifference(
        @NotNull Set<UUID> first, @NotNull Set<UUID> second, @NotNull Set<UUID> into) {
      first.stream().filter(id -> !second.contains(id)).forEach(into::add);
      second.stream().filter(id -> !first.contains(id)).forEach(into::add);
    }
  }

  /**
   * What one ship type held before a write.
   *
   * @param guid whether it held a P4K GUID
   * @param pledgeMark whether the pledge dataset listed it
   */
  record Held(boolean guid, boolean pledgeMark) {

    /** A type that held neither. */
    static final Held NONE = new Held(false, false);
  }

  /**
   * What one settlement of pending marks did.
   *
   * @param marks how many concept marks it moved
   * @param loaners what it did to the members' loaners
   * @param runId the run of the newest APPLY whose marks it settled, or {@code null} when none was
   *     pending
   */
  record Settled(int marks, @NotNull LoanerGrantOutcome loaners, @Nullable UUID runId) {}
}
