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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.TransactionMemo;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The exclusive loaner-grants lock every catalogue trigger takes at its start (REQ-HANGAR-031),
 * with the concept-ship grants the trigger starts from (REQ-HANGAR-013, ADR-0421 amendment 2): the
 * transaction's first lock reads them, and each settlement ({@link CatalogueTriggerEffects}) hears
 * the concept types regranted since, so the unit overviews hear only of the types whose loaners
 * changed. A transaction without a known start counts every concept type as regranted. The noted
 * grants live as long as the transaction; every caller runs inside one.
 */
@Component
@RequiredArgsConstructor
public class LoanerGrantsLock {

  /** The start of a transaction that cannot tell what it started from: no concept type. */
  private static final ConceptShipGrants UNKNOWN = new ConceptShipGrants(Map.of());

  private final ShipTypeRepository shipTypes;
  private final LoanerGrants grants;

  /**
   * Takes the loaner-grants lock exclusively for the transaction and, on its first lock, notes the
   * concept-ship grants as they stand. A trigger calls it before it reads the matrix, a text or a
   * mark, and before its first ship-type write.
   */
  public void lock() {
    shipTypes.lockLoanerGrants();
    Start start = start();
    if (!start.noted) {
      start.note(read());
    }
  }

  /**
   * Takes the loaner-grants lock exclusively and notes earlier grants as the transaction's start:
   * the grants before a committed P4K APPLY, for its settlement.
   *
   * @param before the grants the settlement compares with
   */
  void lockSince(@NotNull ConceptShipGrants before) {
    shipTypes.lockLoanerGrants();
    start().note(before);
  }

  /**
   * Takes the loaner-grants lock exclusively for a settlement that cannot tell what it started
   * from, so it counts every concept type as regranted.
   */
  void lockWithoutStart() {
    lockSince(UNKNOWN);
  }

  /**
   * Reads the concept-ship grants as they stand.
   *
   * @return every concept ship type with the loaner types it grants
   */
  @NotNull
  ConceptShipGrants read() {
    List<UUID> conceptTypes = shipTypes.findConceptShipIds();
    return ConceptShipGrants.of(conceptTypes, grants.grantedBy(conceptTypes));
  }

  /**
   * Lists the concept types regranted since the transaction's start or its last settlement, then
   * makes the grants as they stand the start of its next settlement.
   *
   * @return the regranted concept types; every concept type when the start is unknown
   */
  @NotNull
  @Unmodifiable
  Set<UUID> regranted() {
    ConceptShipGrants now = read();
    Start start = start();
    Set<UUID> regranted = now.changedSince(start.grants);
    start.note(now);
    return regranted;
  }

  /**
   * Returns the start bound to the running transaction.
   *
   * @return the transaction's start, unknown until noted
   */
  @NotNull
  private Start start() {
    return TransactionMemo.bound(this, Start.class, Start::new);
  }

  /** The grants a transaction's next settlement compares with. */
  private static final class Start {

    /** Whether a lock noted the start; the first lock of a transaction notes it. */
    private boolean noted;

    /** The grants compared with, {@link #UNKNOWN} until noted. */
    private ConceptShipGrants grants = UNKNOWN;

    /**
     * Notes the grants the next settlement compares with.
     *
     * @param compared the grants
     */
    void note(@NotNull ConceptShipGrants compared) {
      grants = compared;
      noted = true;
    }
  }
}
