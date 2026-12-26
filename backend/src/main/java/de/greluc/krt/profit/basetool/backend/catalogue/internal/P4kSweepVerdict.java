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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the orphan sweep does with a kind's rows the catalogue does not list (REQ-P4K-011,
 * REQ-P4K-012).
 *
 * @param outcome the sweep's outcome
 * @param base the rows the mass guard takes the share of
 * @param guarded whether the removal needs the admin's release
 */
record P4kSweepVerdict(
    @NotNull P4kSweepOutcome outcome, @NotNull P4kMassGuard.Base base, boolean guarded) {

  /**
   * Decides on a kind without changing the guard's state.
   *
   * @param kind the kind
   * @param catalogue the catalogue
   * @param unlisted the live rows whose GUID the catalogue does not list
   * @param guard the run's mass guard
   * @return the verdict
   */
  @NotNull
  static P4kSweepVerdict of(
      @NotNull P4kKind kind,
      @NotNull P4kCatalogue catalogue,
      int unlisted,
      @NotNull P4kMassGuard guard) {
    P4kSweepOutcome obstacle = obstacle(catalogue.records(kind), catalogue.head().isComplete(kind));
    if (obstacle != null) {
      return new P4kSweepVerdict(obstacle, P4kMassGuard.Base.of(guard.live(kind)), false);
    }
    P4kMassGuard.Base base = guard.base(kind);
    boolean guarded = base.isExceededBy(unlisted);
    boolean held = guarded && !guard.covers(kind, null, unlisted);
    return new P4kSweepVerdict(
        held ? P4kSweepOutcome.SKIPPED_MASS_GUARD : P4kSweepOutcome.SWEPT, base, guarded);
  }

  /**
   * Tells why the catalogue's records of a kind do not tell which rows are gone.
   *
   * @param records the kind's records
   * @param complete whether the catalogue states the kind complete
   * @return the reason, or {@code null} when they name every record of the kind once
   */
  @Nullable
  private static P4kSweepOutcome obstacle(
      @NotNull List<? extends P4kRecord> records, boolean complete) {
    if (records.isEmpty()) {
      return P4kSweepOutcome.SKIPPED_EMPTY;
    }
    if (!complete) {
      return P4kSweepOutcome.SKIPPED_PARTIAL;
    }
    Set<UUID> seen = new HashSet<>();
    boolean repeated = false;
    for (P4kRecord record : records) {
      UUID guid = record.parsedGuid();
      if (guid == null) {
        return P4kSweepOutcome.SKIPPED_PARTIAL;
      }
      repeated |= !seen.add(guid);
    }
    return repeated ? P4kSweepOutcome.SKIPPED_DUPLICATE_GUID : null;
  }

  /**
   * Whether the sweep retires the unlisted rows.
   *
   * @return {@code true} for {@link P4kSweepOutcome#SWEPT}
   */
  boolean sweeps() {
    return outcome == P4kSweepOutcome.SWEPT;
  }

  /**
   * Whether the catalogue's records tell which rows are gone, so the mass guard judged them.
   *
   * @return {@code false} when the sweep skipped the kind for its records
   */
  boolean isJudged() {
    return sweeps() || outcome == P4kSweepOutcome.SKIPPED_MASS_GUARD;
  }
}
