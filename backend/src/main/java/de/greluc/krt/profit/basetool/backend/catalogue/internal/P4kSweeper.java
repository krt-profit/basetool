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
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The orphan sweep of a P4K run (REQ-P4K-011, REQ-P4K-012, ADR-0336): per kind, on a valid census
 * only, it stamps {@code p4k_deleted_at} on every P4K-known row whose GUID the catalogue no longer
 * lists, unless the mass guard ({@link P4kMassGuard}) holds that back and the admin did not release
 * the kind. Runs after the reconcilers, inside the run's transaction; a preview computes the same
 * report and writes nothing.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class P4kSweeper {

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
   * Decides what the sweep does with one kind, once per run. It leaves out the rows the run itself
   * adds (REQ-P4K-012), so it holds before the sweep as well.
   *
   * @param catalogue the catalogue
   * @param kind a kind the sweep covers
   * @param context the run, whose reconciler of the kind is done
   * @return the plan
   */
  @NotNull
  P4kSweepPlan plan(
      @NotNull P4kCatalogue catalogue, @NotNull P4kKind kind, @NotNull P4kImportContext context) {
    return context.sweepPlan(kind, _ -> decide(catalogue, kind, context));
  }

  /**
   * Compares the live rows of one kind with the catalogue.
   *
   * @param catalogue the catalogue
   * @param kind the kind
   * @param context the run, whose mass guard learns that the run judged every row of the kind
   * @return the plan
   */
  @NotNull
  private P4kSweepPlan decide(
      @NotNull P4kCatalogue catalogue, @NotNull P4kKind kind, @NotNull P4kImportContext context) {
    List<? extends P4kRecord> records = catalogue.records(kind);
    Set<UUID> listed =
        records.stream()
            .map(P4kRecord::parsedGuid)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    List<P4kKnownRow> unlisted =
        P4kKnownRows.read(entityManager, P4kSweepTarget.of(kind).liveRowsQuery(), kind, context)
            .stream()
            .filter(row -> !listed.contains(row.guid()))
            .toList();
    P4kMassGuard guard = context.getMassGuard();
    P4kSweepVerdict verdict = P4kSweepVerdict.of(kind, catalogue, unlisted.size(), guard);
    if (verdict.isJudged()) {
      guard.settle(kind, null);
    } else if (catalogue.head().isComplete(kind) && !records.isEmpty()) {
      log.warn(
          "P4K sweep of {} skipped, a GUID is unreadable or repeated: {}.",
          kind,
          verdict.outcome());
    }
    if (verdict.guarded() && !verdict.sweeps()) {
      guard.hold(kind, null);
    }
    return new P4kSweepPlan(verdict, unlisted);
  }

  /**
   * Sweeps one kind and records the outcome in the report. A row that took another record over in
   * this run (REQ-P4K-116) has not vanished. An APPLY that keeps rows the catalogue does not list
   * withdraws their origins (REQ-P4K-085).
   *
   * @param catalogue the catalogue
   * @param kind the kind
   * @param context the run
   * @return whether the kind was swept only because of the override
   */
  private boolean sweepKind(
      @NotNull P4kCatalogue catalogue, @NotNull P4kKind kind, @NotNull P4kImportContext context) {
    P4kSweepTarget target = P4kSweepTarget.of(kind);
    P4kSweepPlan plan = plan(catalogue, kind, context);
    List<P4kKnownRow> unlisted =
        plan.unlisted().stream().filter(row -> !context.hasMoved(kind, row.id())).toList();
    P4kSweepVerdict verdict = plan.verdict();
    P4kImportReport report = context.getReport();
    report.sweep(kind, verdict.outcome(), verdict.base(), verdict.isJudged() ? unlisted.size() : 0);
    if (!verdict.sweeps()) {
      keep(target, unlisted, context);
      return false;
    }
    unlisted.forEach(row -> report.vanished(kind, row));
    if (context.isApply()) {
      change(
          target.rowsByIdQuery(), Map.of(), unlisted, row -> row.setP4kDeletedAt(context.getNow()));
    }
    return verdict.guarded();
  }

  /**
   * Withdraws the origins of the rows an APPLY keeps although the catalogue does not list them,
   * those of their list entries included.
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
      change(
          target.attestedRowsByIdQuery(),
          Map.of("none", P4kValueOrigins.NONE),
          unlisted,
          P4kKeyedRow::withdrawP4kOrigins);
    }
  }

  /**
   * Changes rows through their entities, so the version and update time of a changed one move.
   *
   * @param query the JPQL that loads the rows of the parameter {@code ids}
   * @param parameters the query's other parameters
   * @param rows the rows
   * @param change the change
   */
  private void change(
      @NotNull String query,
      @NotNull Map<String, Object> parameters,
      @NotNull List<P4kKnownRow> rows,
      @NotNull Consumer<P4kKeyedRow> change) {
    P4kLinkDiff.inChunks(
        rows.stream().map(P4kKnownRow::id).toList(),
        ids -> {
          TypedQuery<P4kKeyedRow> typed =
              entityManager.createQuery(query, P4kKeyedRow.class).setParameter("ids", ids);
          parameters.forEach(typed::setParameter);
          typed.getResultList().forEach(change);
        });
  }
}
