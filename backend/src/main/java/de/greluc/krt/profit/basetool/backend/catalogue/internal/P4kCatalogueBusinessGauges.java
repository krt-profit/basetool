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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGauges;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The P4K catalogue's business gauges (REQ-OBS-022): whether an import is due, what the last APPLY
 * run did per kind and outcome, its unknown grade and class values and port types, its {@code
 * itemClass} null share and that share's change against the previous run, whether its mass guard
 * held the pledge dataset (REQ-P4K-087), the stamped rows and the open review cases. Tags are the
 * bounded {@code kind} and {@code outcome} only; the orphan sweep's mass guard has no gauge.
 */
@Component
@RequiredArgsConstructor
public class P4kCatalogueBusinessGauges implements BusinessGaugeSource {

  private final P4kImportDueService dueService;
  private final P4kImportRunRepository runRepository;
  private final P4kImportChangeRepository changeRepository;
  private final P4kReviewCaseRepository reviewCaseRepository;
  private final P4kStampedRows stampedRows;
  private final P4kCatalogueRevision revision;

  /** The longest the counts go without being read again when no P4K write moved them. */
  static final Duration RECOUNT_AFTER = Duration.ofHours(1);

  /** The revision the counts were last read at; none before the first sample. */
  private long countedRevision = -1;

  /** When the counts were last read. */
  @NotNull private Instant countedAt = Instant.EPOCH;

  /** When the oldest open review case was opened, {@code null} while none is open. */
  @Nullable private Instant oldestOpenCaseCreatedAt;

  private final AtomicLong due = new AtomicLong();
  private final List<KindGauges> kindGauges = new ArrayList<>();
  private final AtomicLong unknownGrades = new AtomicLong();
  private final AtomicLong unknownClasses = new AtomicLong();
  private final AtomicLong unknownPortTypes = new AtomicLong();
  private final AtomicReference<Double> classNullRatio = new AtomicReference<>(Double.NaN);
  private final AtomicReference<Double> classNullRatioChange = new AtomicReference<>(0.0d);
  private final AtomicLong pledgeDatasetHeld = new AtomicLong();
  private final AtomicLong oldestOpenCaseAge = new AtomicLong();

  @Override
  public void register(@NotNull MeterRegistry registry) {
    BusinessGauges.countGauge(registry, CatalogueMetricNames.P4K_IMPORT_DUE, due);
    for (P4kKind kind : P4kKind.values()) {
      Map<RunOutcome, AtomicLong> rows = new EnumMap<>(RunOutcome.class);
      for (RunOutcome outcome : RunOutcome.values()) {
        AtomicLong holder = new AtomicLong();
        rows.put(outcome, holder);
        Gauge.builder(
                CatalogueMetricNames.P4K_IMPORT_LAST_RUN_ROWS, holder, AtomicLong::doubleValue)
            .tag(MetricNames.TAG_KIND, kind.name())
            .tag(MetricNames.TAG_OUTCOME, outcome.tagValue())
            .register(registry);
      }
      kindGauges.add(
          new KindGauges(
              kind,
              rows,
              kindGauge(registry, CatalogueMetricNames.P4K_CATALOGUE_STAMPED_ROWS, kind),
              kindGauge(registry, CatalogueMetricNames.P4K_REVIEW_CASES_OPEN, kind)));
    }
    BusinessGauges.countGauge(
        registry, CatalogueMetricNames.P4K_IMPORT_LAST_RUN_UNKNOWN_GRADES, unknownGrades);
    BusinessGauges.countGauge(
        registry, CatalogueMetricNames.P4K_IMPORT_LAST_RUN_UNKNOWN_CLASSES, unknownClasses);
    BusinessGauges.countGauge(
        registry, CatalogueMetricNames.CATALOGUE_PORT_TYPES_UNKNOWN, unknownPortTypes);
    Gauge.builder(
            CatalogueMetricNames.P4K_IMPORT_LAST_RUN_ITEM_CLASS_NULL_RATIO,
            classNullRatio,
            AtomicReference::get)
        .register(registry);
    Gauge.builder(
            CatalogueMetricNames.P4K_IMPORT_LAST_RUN_ITEM_CLASS_NULL_RATIO_CHANGE,
            classNullRatioChange,
            AtomicReference::get)
        .register(registry);
    BusinessGauges.countGauge(
        registry, CatalogueMetricNames.P4K_IMPORT_LAST_RUN_PLEDGE_DATASET_HELD, pledgeDatasetHeld);
    BusinessGauges.ageGauge(
        registry, CatalogueMetricNames.P4K_REVIEW_CASE_OPEN_OLDEST_AGE, oldestOpenCaseAge);
  }

  /**
   * Samples the gauges. The due signal, which the Wiki and UEX syncs move, and the oldest open
   * case's age are fresh every time; the run, stamp and case counts are read again only after a P4K
   * write ({@link P4kCatalogueRevision}) or once {@link #RECOUNT_AFTER} has passed, which bounds
   * what a Wiki or UEX merge of two P4K rows leaves stale.
   */
  @Override
  public void sample() {
    due.set(dueService.evaluate().due() ? 1L : 0L);
    long current = revision.current();
    Instant now = Instant.now();
    if (current != countedRevision || countedAt.plus(RECOUNT_AFTER).isBefore(now)) {
      countedRevision = current;
      countedAt = now;
      recount();
    }
    oldestOpenCaseAge.set(BusinessGauges.ageSeconds(oldestOpenCaseCreatedAt));
  }

  /** Reads the run, stamp and review-case figures the P4K writes move. */
  private void recount() {
    List<P4kImportRun> lastTwo = runRepository.findTop2ByOrderByAppliedAtDesc();
    P4kImportRun last = lastTwo.isEmpty() ? null : lastTwo.getFirst();
    P4kImportRun previous = lastTwo.size() > 1 ? lastTwo.get(1) : null;
    sampleUnknownValues(last);
    sampleClassNullShare(last, previous);
    Map<P4kKind, P4kImportRunKind> lastRows = new EnumMap<>(P4kKind.class);
    if (last != null) {
      last.getKinds().forEach(row -> lastRows.put(row.getKind(), row));
    }
    samplePledgeDatasetHeld(lastRows.get(P4kKind.SHIP_PLEDGE));
    for (KindGauges gauges : kindGauges) {
      P4kImportRunKind row = lastRows.get(gauges.kind());
      gauges.rows().forEach((outcome, holder) -> holder.set(row == null ? 0L : outcome.count(row)));
      gauges.stamped().set(stampedRows.count(gauges.kind()));
      gauges
          .openCases()
          .set(reviewCaseRepository.countByStatusAndKind(P4kReviewStatus.OPEN, gauges.kind()));
    }
    oldestOpenCaseCreatedAt =
        reviewCaseRepository.findOldestCreatedAtByStatus(P4kReviewStatus.OPEN);
  }

  /**
   * Writes the last run's unknown grade and class values and port types.
   *
   * @param last the last run, or {@code null} before the first
   */
  private void sampleUnknownValues(@Nullable P4kImportRun last) {
    unknownGrades.set(last == null ? 0L : unknownItemValues(last, P4kItemReconciler.GRADE));
    unknownClasses.set(last == null ? 0L : unknownItemValues(last, P4kItemReconciler.ITEM_CLASS));
    unknownPortTypes.set(
        last == null
            ? 0L
            : changeRepository.countDistinctNewValues(
                last.getId(), P4kChangeType.UNKNOWN_VALUE, P4kImportReport.PORT_TYPE_FIELD));
  }

  private long unknownItemValues(@NotNull P4kImportRun run, @NotNull String field) {
    return changeRepository.countByRunIdAndKindAndChangeTypeAndFieldName(
        run.getId(), P4kKind.ITEM, P4kChangeType.UNKNOWN_VALUE, field);
  }

  /**
   * Writes the last run's {@code itemClass} null share, {@code NaN} when unknown, and its change
   * against the previous run, {@code 0} when either share is unknown.
   *
   * @param last the last run, or {@code null}
   * @param previous the run before it, or {@code null}
   */
  private void sampleClassNullShare(@Nullable P4kImportRun last, @Nullable P4kImportRun previous) {
    Double lastShare = last == null ? null : last.getItemClassNullShare();
    Double previousShare = previous == null ? null : previous.getItemClassNullShare();
    classNullRatio.set(lastShare == null ? Double.NaN : lastShare);
    classNullRatioChange.set(
        lastShare == null || previousShare == null ? 0.0d : lastShare - previousShare);
  }

  /**
   * Writes {@code 1} when the mass guard held the pledge dataset in the last run, else {@code 0}.
   *
   * @param pledgeRow the last run's pledge-dataset row, or {@code null} without a run or a row
   */
  private void samplePledgeDatasetHeld(@Nullable P4kImportRunKind pledgeRow) {
    pledgeDatasetHeld.set(
        pledgeRow != null && pledgeRow.getSweep() == P4kSweepOutcome.SKIPPED_MASS_GUARD ? 1L : 0L);
  }

  @NotNull
  private static AtomicLong kindGauge(
      @NotNull MeterRegistry registry, @NotNull String name, @NotNull P4kKind kind) {
    AtomicLong holder = new AtomicLong();
    Gauge.builder(name, holder, AtomicLong::doubleValue)
        .tag(MetricNames.TAG_KIND, kind.name())
        .register(registry);
    return holder;
  }

  /**
   * The gauge holders of one kind.
   *
   * @param kind the kind
   * @param rows the last run's count per outcome
   * @param stamped the stamped rows
   * @param openCases the open review cases
   */
  private record KindGauges(
      @NotNull P4kKind kind,
      @NotNull Map<RunOutcome, AtomicLong> rows,
      @NotNull AtomicLong stamped,
      @NotNull AtomicLong openCases) {}

  /** The six result counts of a run's kind, each an {@code outcome} tag value. */
  private enum RunOutcome {
    MATCHED,
    UNMATCHED,
    ADDED,
    VANISHED,
    REAPPEARED,
    CHANGED;

    long count(@NotNull P4kImportRunKind kindRow) {
      return switch (this) {
        case MATCHED -> kindRow.getMatched();
        case UNMATCHED -> kindRow.getUnmatched();
        case ADDED -> kindRow.getAdded();
        case VANISHED -> kindRow.getVanished();
        case REAPPEARED -> kindRow.getReappeared();
        case CHANGED -> kindRow.getChanged();
      };
    }

    @NotNull
    String tagValue() {
      return name().toLowerCase(Locale.ROOT);
    }
  }
}
