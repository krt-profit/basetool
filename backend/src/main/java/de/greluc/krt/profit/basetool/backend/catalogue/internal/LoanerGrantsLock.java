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
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The exclusive loaner-grants lock every catalogue trigger takes at its start (REQ-HANGAR-031),
 * with what the catalogue holds for the loaners when the trigger starts (REQ-HANGAR-013,
 * REQ-HANGAR-040, ADR-0421 amendments 2 and 3): the transaction's first lock reads a {@link
 * LoanerCatalogueSnapshot}, and each settlement ({@link CatalogueTriggerEffects}) hears the concept
 * types regranted since and whether anything the loaner pages show from the catalogue changed, so
 * the unit overviews hear only of the types whose loaners changed and the loaner pages only of a
 * change they show. A transaction without a known start counts every concept type as regranted and
 * everything as changed. The noted snapshot lives as long as the transaction; every caller runs
 * inside one.
 */
@Component
@RequiredArgsConstructor
public class LoanerGrantsLock {

  private final ShipTypeRepository shipTypes;
  private final LoanerGrants grants;

  /**
   * Takes the loaner-grants lock exclusively for the transaction and, on its first lock, notes what
   * the catalogue holds for the loaners as it stands. A trigger calls it before it reads the
   * matrix, a text or a mark, and before its first ship-type write.
   */
  public void lock() {
    shipTypes.lockLoanerGrants();
    Start start = start();
    if (!start.noted) {
      start.note(read());
    }
  }

  /**
   * Takes the loaner-grants lock exclusively and notes an earlier snapshot as the transaction's
   * start: the one before a committed P4K APPLY, for its settlement.
   *
   * @param before the snapshot the settlement compares with
   */
  void lockSince(@NotNull LoanerCatalogueSnapshot before) {
    shipTypes.lockLoanerGrants();
    start().note(before);
  }

  /**
   * Takes the loaner-grants lock exclusively for a settlement that cannot tell what it started
   * from, so it counts every concept type as regranted and everything as changed.
   */
  void lockWithoutStart() {
    lockSince(LoanerCatalogueSnapshot.UNKNOWN);
  }

  /**
   * Reads what the catalogue holds for the loaners as it stands.
   *
   * @return every concept ship type with the loaner types it grants, and every ship type as the
   *     loaner pages show it
   */
  @NotNull
  LoanerCatalogueSnapshot read() {
    List<UUID> conceptTypes = shipTypes.findConceptShipIds();
    return LoanerCatalogueSnapshot.of(
        ConceptShipGrants.of(conceptTypes, grants.grantedBy(conceptTypes)),
        shipTypes.findShownShipTypes());
  }

  /**
   * Compares the catalogue with the transaction's start or its last settlement, then makes it as it
   * stands the start of the next settlement.
   *
   * @return the regranted concept types and whether anything the loaner pages show changed; every
   *     concept type and a change when the start is unknown
   */
  @NotNull
  LoanerCatalogueChange compareWithStart() {
    LoanerCatalogueSnapshot now = read();
    Start start = start();
    LoanerCatalogueChange change = now.changeSince(start.snapshot);
    start.note(now);
    return change;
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

  /** The snapshot a transaction's next settlement compares with. */
  private static final class Start {

    /** Whether a lock noted the start; the first lock of a transaction notes it. */
    private boolean noted;

    /** The snapshot compared with, {@link LoanerCatalogueSnapshot#UNKNOWN} until noted. */
    private LoanerCatalogueSnapshot snapshot = LoanerCatalogueSnapshot.UNKNOWN;

    /**
     * Notes the snapshot the next settlement compares with.
     *
     * @param compared the snapshot
     */
    void note(@NotNull LoanerCatalogueSnapshot compared) {
      snapshot = compared;
      noted = true;
    }
  }
}
