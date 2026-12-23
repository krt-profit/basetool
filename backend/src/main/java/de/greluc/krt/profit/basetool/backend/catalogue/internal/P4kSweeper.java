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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The orphan sweep of a P4K run (REQ-P4K-011, REQ-P4K-012, ADR-0336): per kind, on a valid census
 * only, it stamps {@code p4k_deleted_at} on every P4K-known row whose GUID the catalogue no longer
 * lists, unless that would stamp more than {@value #MASS_GUARD_PERCENT} % of the kind's live
 * P4K-known rows and the admin did not override the guard. Runs after the reconcilers, inside the
 * run's transaction; a preview computes the same report and writes nothing.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class P4kSweeper {

  /**
   * The share of a kind's live P4K-known rows, those no sweep stamped yet, above which the sweep
   * needs the admin's override.
   */
  static final int MASS_GUARD_PERCENT = 5;

  private final EntityManager entityManager;

  /**
   * Sweeps every kind of the run the orphan sweep covers ({@link P4kKind#isSwept()}).
   *
   * @param catalogue the catalogue
   * @param context the run, already reconciled
   * @return the kinds the sweep stamped only because of the override, for their audit events
   */
  @NotNull
  @Unmodifiable
  public List<P4kKind> sweep(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    List<P4kKind> overridden = new ArrayList<>();
    for (P4kKind kind : P4kKind.values()) {
      if (kind.isSwept() && sweepKind(catalogue, kind, context)) {
        overridden.add(kind);
      }
    }
    return List.copyOf(overridden);
  }

  /**
   * Whether stamping or removing a number of rows passes the mass guard.
   *
   * @param live the live P4K-known rows of a kind, those no sweep stamped yet, or the rows of a
   *     table
   * @param toStamp the rows the run would stamp or remove
   * @return {@code true} when that is more than {@value #MASS_GUARD_PERCENT} % of the live rows
   */
  static boolean exceedsMassGuard(int live, int toStamp) {
    return (long) toStamp * 100 > (long) live * MASS_GUARD_PERCENT;
  }

  /**
   * Sweeps one kind and records the outcome in the report. An APPLY that keeps rows the catalogue
   * does not list withdraws their origins (REQ-P4K-085).
   *
   * @param catalogue the catalogue
   * @param kind the kind
   * @param context the run
   * @return whether the kind was swept only because of the override
   */
  private boolean sweepKind(
      @NotNull P4kCatalogue catalogue, @NotNull P4kKind kind, @NotNull P4kImportContext context) {
    P4kSweepTarget target = P4kSweepTarget.of(kind);
    List<? extends P4kRecord> records = catalogue.records(kind);
    P4kSweepOutcome obstacle = obstacle(kind, records, catalogue.head().isComplete(kind));
    Set<UUID> listed =
        records.stream()
            .map(P4kRecord::parsedGuid)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    List<P4kKnownRow> live = liveRows(target);
    List<P4kKnownRow> unlisted = live.stream().filter(row -> !listed.contains(row.guid())).toList();
    P4kImportReport report = context.getReport();
    if (obstacle != null) {
      report.sweep(kind, obstacle, live.size(), 0);
      keep(target, unlisted, context);
      return false;
    }
    boolean guarded = exceedsMassGuard(live.size(), unlisted.size());
    if (guarded && !context.isOverrideMassGuard()) {
      report.sweep(kind, P4kSweepOutcome.SKIPPED_MASS_GUARD, live.size(), unlisted.size());
      keep(target, unlisted, context);
      return false;
    }
    report.sweep(kind, P4kSweepOutcome.SWEPT, live.size(), unlisted.size());
    unlisted.forEach(row -> report.vanished(kind, row));
    if (context.isApply()) {
      change(target, unlisted, row -> row.setP4kDeletedAt(context.getNow()));
    }
    return guarded;
  }

  /**
   * Tells why the catalogue's records of a kind do not tell which rows are gone.
   *
   * @param kind the kind
   * @param records the kind's records
   * @param complete whether the catalogue states the kind complete
   * @return the reason, or {@code null} when they name every record of the kind once
   */
  @Nullable
  private static P4kSweepOutcome obstacle(
      @NotNull P4kKind kind, @NotNull List<? extends P4kRecord> records, boolean complete) {
    if (records.isEmpty()) {
      return P4kSweepOutcome.SKIPPED_EMPTY;
    }
    if (!complete) {
      return P4kSweepOutcome.SKIPPED_PARTIAL;
    }
    Set<UUID> seen = new HashSet<>();
    P4kSweepOutcome repeated = null;
    for (P4kRecord record : records) {
      UUID guid = record.parsedGuid();
      if (guid == null) {
        log.warn("P4K sweep of {} skipped: a record has no readable GUID.", kind);
        return P4kSweepOutcome.SKIPPED_PARTIAL;
      }
      if (!seen.add(guid) && repeated == null) {
        log.warn("P4K sweep of {} skipped: GUID {} occurs twice in the catalogue.", kind, guid);
        repeated = P4kSweepOutcome.SKIPPED_DUPLICATE_GUID;
      }
    }
    return repeated;
  }

  /**
   * Reads the live P4K-known rows of a kind, the base of the sweep and of its mass guard.
   *
   * @param target the kind's table
   * @return every row with a P4K GUID that no sweep stamped yet
   */
  @NotNull
  private List<P4kKnownRow> liveRows(@NotNull P4kSweepTarget target) {
    return entityManager.createQuery(target.liveRowsQuery(), P4kKnownRow.class).getResultList();
  }

  /**
   * Withdraws the origins of the rows an APPLY keeps although the catalogue does not list them.
   *
   * @param target the kind's table
   * @param unlisted the rows
   * @param context the run
   */
  private void keep(
      @NotNull P4kSweepTarget target,
      @NotNull List<P4kKnownRow> unlisted,
      @NotNull P4kImportContext context) {
    if (context.isApply()) {
      change(target, unlisted, row -> row.setP4kValueOrigins(P4kValueOrigins.NONE));
    }
  }

  /**
   * Changes rows through their entities, so the version and update time of a changed one move.
   *
   * @param target the kind's table
   * @param rows the rows
   * @param change the change
   */
  private void change(
      @NotNull P4kSweepTarget target,
      @NotNull List<P4kKnownRow> rows,
      @NotNull Consumer<P4kKeyedRow> change) {
    P4kLinkDiff.inChunks(
        rows.stream().map(P4kKnownRow::id).toList(),
        ids ->
            entityManager
                .createQuery(target.rowsByIdQuery(), P4kKeyedRow.class)
                .setParameter("ids", ids)
                .getResultList()
                .forEach(change));
  }
}
