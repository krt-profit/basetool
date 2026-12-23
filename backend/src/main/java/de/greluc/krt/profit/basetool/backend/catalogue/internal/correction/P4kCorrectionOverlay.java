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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportReport;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kKeptLists;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRunResolvedCases;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kUnreadStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The corrections overlay of the P4K import (REQ-P4K-092, ADR-0454): applies the live corrections
 * to the parsed export before any reconciler runs and states, per correction, what it found. A
 * curator's correction wins over an scmdb one on the same address and, when their values differ,
 * raises a case (REQ-P4K-098); a correction whose record the export does not list rests. The
 * overlay only reads; {@link P4kCorrectionRunSettlement} writes what an APPLY found.
 */
@Component
@RequiredArgsConstructor
public class P4kCorrectionOverlay {

  /** The prefix of a correction case's stable key. */
  private static final String CASE_KEY_PREFIX = "correction:";

  private final P4kCorrectionRepository repository;
  private final P4kCorrectionValues values;
  private final P4kKeptLists keptLists;

  /**
   * What one correction did in a run.
   *
   * @param correction the correction
   * @param record the record it addresses as the export lists it
   * @param seenRaw the raw value as JSON, {@code null} when the path reaches nothing
   * @param applied whether the run replaced the raw value
   * @param reason the review reason the run found, or {@code null}
   * @param caseGuid the GUID of that case, or {@code null}
   */
  public record Outcome(
      @NotNull P4kCorrection correction,
      @NotNull P4kRecord record,
      @Nullable String seenRaw,
      boolean applied,
      @Nullable P4kReviewReason reason,
      @Nullable UUID caseGuid) {}

  /**
   * The overlaid catalogue and what each live correction did.
   *
   * @param catalogue the catalogue the reconcilers read
   * @param outcomes the outcome of each correction that met its record
   * @param resting the corrections that rest: their record is not in the export, or a curator's
   *     correction of the same address wins over them
   * @param report the report rows, in the order the run found them
   * @param caseCorrections the correction each found case is about, by case GUID
   * @param applied the applied corrections of each record, by kind and GUID
   */
  public record Result(
      @NotNull P4kCatalogue catalogue,
      @NotNull @Unmodifiable List<Outcome> outcomes,
      @NotNull @Unmodifiable List<P4kCorrection> resting,
      @NotNull @Unmodifiable List<ReportRow> report,
      @NotNull @Unmodifiable Map<UUID, UUID> caseCorrections,
      @NotNull @Unmodifiable Map<P4kKind, Map<UUID, P4kRecordCorrections>> applied) {

    /**
     * Copies the lists and the maps.
     *
     * @param catalogue the catalogue
     * @param outcomes the outcomes
     * @param resting the resting corrections
     * @param report the report rows
     * @param caseCorrections the correction of each case
     * @param applied the applied corrections of each record
     */
    public Result {
      outcomes = List.copyOf(outcomes);
      resting = List.copyOf(resting);
      report = List.copyOf(report);
      caseCorrections = Map.copyOf(caseCorrections);
      applied = Map.copyOf(applied);
    }

    /**
     * Adds review findings made before the overlay, such as the scmdb mapping's, ahead of its own.
     *
     * @param findings the case rows, each made by {@link ReportRow#finding}
     * @return the result with the findings in its report
     */
    @NotNull
    public Result withFindings(@NotNull List<ReportRow> findings) {
      List<ReportRow> rows = new ArrayList<>(findings.size() + report.size());
      rows.addAll(findings);
      rows.addAll(report);
      return new Result(catalogue, outcomes, resting, rows, caseCorrections, applied);
    }

    /**
     * Writes the run's {@code CORRECTED} rows and review findings into its report.
     *
     * @param target the run's report
     */
    public void reportInto(@NotNull P4kImportReport target) {
      for (ReportRow row : report) {
        row.writeInto(target);
      }
    }
  }

  /**
   * One report row the overlay found: a replaced value or a review case.
   *
   * @param kind the kind
   * @param record the record, the case record for a review case
   * @param field the field path and list index of a replaced value, else {@code null}
   * @param rawValue the raw value for the report, {@code null} for a game text
   * @param correctedValue the corrected value for the report, {@code null} for a game text
   * @param reason the review reason of a case, else {@code null}
   */
  public record ReportRow(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @Nullable String field,
      @Nullable String rawValue,
      @Nullable String correctedValue,
      @Nullable P4kReviewReason reason) {

    /**
     * Makes the row of a review case about a record of the export.
     *
     * @param kind the record's kind
     * @param record the record as the export lists it
     * @param caseGuid the case's stable GUID
     * @param reason the case's reason
     * @return the row
     */
    @NotNull
    public static ReportRow finding(
        @NotNull P4kKind kind,
        @NotNull P4kRecord record,
        @NotNull UUID caseGuid,
        @NotNull P4kReviewReason reason) {
      return new ReportRow(
          kind, new P4kCorrectionCaseRecord(caseGuid, record), null, null, null, reason);
    }

    /**
     * Returns the GUID of the case the row reports.
     *
     * @return the case GUID, {@code null} for a replaced value
     */
    @Nullable
    UUID caseGuid() {
      return reason == null ? null : record.parsedGuid();
    }

    /**
     * Writes the row into a report.
     *
     * @param target the report
     */
    void writeInto(@NotNull P4kImportReport target) {
      if (reason == null) {
        target.corrected(kind, record, Objects.requireNonNull(field), rawValue, correctedValue);
      } else {
        target.review(kind, record, Objects.requireNonNull(record.parsedGuid()), reason, null);
      }
    }
  }

  /**
   * Applies the live corrections to a parsed export.
   *
   * @param raw the export as the reader parsed it
   * @return the overlaid catalogue and what each correction did
   */
  @Transactional(readOnly = true)
  @NotNull
  public Result overlay(@NotNull P4kCatalogue raw) {
    Map<P4kKind, Map<UUID, List<P4kCorrection>>> byRecord = new EnumMap<>(P4kKind.class);
    List<P4kCorrection> resting = new ArrayList<>();
    Map<UUID, P4kCorrection> beaten = new HashMap<>();
    for (P4kCorrection correction :
        winners(repository.findByLiftedAtIsNullOrderByCreatedAtAscIdAsc(), resting, beaten)) {
      byRecord
          .computeIfAbsent(correction.getKind(), _ -> new HashMap<>())
          .computeIfAbsent(correction.getRecordGuid(), _ -> new ArrayList<>())
          .add(correction);
    }
    List<Outcome> outcomes = new ArrayList<>();
    List<ReportRow> report = new ArrayList<>();
    Map<UUID, UUID> caseCorrections = new HashMap<>();
    Map<P4kKind, Map<UUID, P4kRecordCorrections>> applied = new EnumMap<>(P4kKind.class);
    P4kCatalogue catalogue = raw;
    for (Map.Entry<P4kKind, Map<UUID, List<P4kCorrection>>> entry : byRecord.entrySet()) {
      P4kKind kind = entry.getKey();
      Map<UUID, List<P4kCorrection>> pending = new HashMap<>(entry.getValue());
      catalogue =
          catalogue.mapRecords(
              kind,
              record -> {
                UUID guid = record.parsedGuid();
                List<P4kCorrection> corrections = guid == null ? null : pending.remove(guid);
                if (guid == null || corrections == null) {
                  return record;
                }
                differing(kind, record, corrections, beaten, report, caseCorrections);
                P4kKeptEntries kept =
                    new P4kKeptEntries((Record) record, keptLists.of(record, raw.head()));
                List<P4kRecordCorrections.Step> steps = new ArrayList<>();
                P4kRecord corrected =
                    apply(kind, record, corrections, kept, outcomes, report, steps);
                applied
                    .computeIfAbsent(kind, _ -> new HashMap<>())
                    .put(guid, new P4kRecordCorrections(record, steps, kept.corrected()));
                return corrected;
              });
      pending.values().forEach(resting::addAll);
    }
    for (Outcome outcome : outcomes) {
      if (outcome.caseGuid() != null) {
        caseCorrections.put(outcome.caseGuid(), outcome.correction().getId());
      }
    }
    return new Result(catalogue, outcomes, resting, report, caseCorrections, applied);
  }

  /**
   * Raises a case for each curator's correction of a record that wins over an scmdb correction of
   * another value (REQ-P4K-098); the case is about the curator's correction, and a new scmdb value
   * opens a new case.
   *
   * @param kind the kind
   * @param record the record as the export lists it
   * @param corrections the record's winning corrections
   * @param beaten the scmdb correction each curator's correction wins over, by the curator's id
   * @param report receives the case rows
   * @param caseCorrections receives the correction of each case
   */
  private static void differing(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull List<P4kCorrection> corrections,
      @NotNull Map<UUID, P4kCorrection> beaten,
      @NotNull List<ReportRow> report,
      @NotNull Map<UUID, UUID> caseCorrections) {
    for (P4kCorrection correction : corrections) {
      P4kCorrection scmdb = beaten.get(correction.getId());
      if (scmdb == null || scmdb.getCorrectedValue().equals(correction.getCorrectedValue())) {
        continue;
      }
      UUID caseGuid =
          caseGuid(correction, P4kReviewReason.SCMDB_CURATOR_DIFFERS, scmdb.getCorrectedValue());
      report.add(ReportRow.finding(kind, record, caseGuid, P4kReviewReason.SCMDB_CURATOR_DIFFERS));
      caseCorrections.put(caseGuid, correction.getId());
    }
  }

  /**
   * Picks the correction that counts on each address: a curator's over an scmdb one.
   *
   * @param live the live corrections, oldest first
   * @param resting receives the corrections that lose
   * @param beaten receives the scmdb correction each curator's correction wins over, by the
   *     curator's id
   * @return the winning corrections, oldest first
   */
  @NotNull
  private static List<P4kCorrection> winners(
      @NotNull List<P4kCorrection> live,
      @NotNull List<P4kCorrection> resting,
      @NotNull Map<UUID, P4kCorrection> beaten) {
    Map<Address, P4kCorrection> winning = new LinkedHashMap<>();
    for (P4kCorrection correction : live) {
      Address address = Address.of(correction);
      P4kCorrection held = winning.get(address);
      if (held == null) {
        winning.put(address, correction);
      } else if (correction.getSource() == P4kCorrectionSource.CURATOR) {
        winning.put(address, correction);
        resting.add(held);
        beaten.put(correction.getId(), held);
      } else {
        resting.add(correction);
        if (held.getSource() == P4kCorrectionSource.CURATOR) {
          beaten.put(held.getId(), correction);
        }
      }
    }
    return List.copyOf(winning.values());
  }

  /**
   * Applies the corrections of one record: replacements in the order they were made, then removals
   * from the highest list index down, so a removal never shifts another's entry. One whose target
   * the record lacks, or whose value the run could not store for sure, changes nothing. The source
   * counts as fixed only when it states the corrected value: a value the catalogue cannot read is
   * replaced even by an equal one.
   *
   * @param kind the kind
   * @param record the record as the export lists it
   * @param corrections its corrections
   * @param kept receives the corrections of the lists the run keeps as stored
   * @param outcomes receives what each correction did
   * @param report receives the report rows
   * @param steps receives the applied corrections
   * @return the corrected record
   */
  @NotNull
  private P4kRecord apply(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull List<P4kCorrection> corrections,
      @NotNull P4kKeptEntries kept,
      @NotNull List<Outcome> outcomes,
      @NotNull List<ReportRow> report,
      @NotNull List<P4kRecordCorrections.Step> steps) {
    List<Planned> planned = new ArrayList<>(corrections.size());
    for (P4kCorrection correction : corrections) {
      planned.add(plan(kind, record, correction));
    }
    planned.sort(
        Comparator.comparing(Planned::removal)
            .thenComparingInt((Planned p) -> p.removal() ? -Objects.requireNonNull(p.index()) : 0));
    Record corrected = (Record) record;
    for (Planned step : planned) {
      P4kCorrection correction = step.correction();
      Record next = step.applyTo(corrected);
      P4kRecordCorrections.Step applied =
          new P4kRecordCorrections.Step(step.path().place(), step.value() == null);
      if (next == null
          || !settles(record, next, steps, applied)
          || !kept.correct(step.path(), step.index(), step.value())) {
        outcomes.add(
            found(
                kind,
                record,
                correction,
                null,
                false,
                P4kReviewReason.CORRECTION_TARGET_MISSING,
                report));
        continue;
      }
      String seenRaw = values.write(step.raw());
      if (Objects.equals(step.raw(), step.value())
          && (step.removal() || next.equals(corrected))
          && !kept.reachedBy(step.path())
          && !P4kUnreadStats.cover(record, step.path().place())) {
        outcomes.add(
            found(
                kind,
                record,
                correction,
                seenRaw,
                false,
                P4kReviewReason.CORRECTION_SOURCE_FIXED,
                report));
        continue;
      }
      steps.add(applied);
      corrected = next;
      boolean gameText = step.gameText();
      report.add(
          new ReportRow(
              kind,
              record,
              field(correction),
              gameText ? null : seenRaw,
              gameText ? null : correction.getCorrectedValue(),
              null));
      boolean changed =
          correction.getSource() == P4kCorrectionSource.CURATOR
              && correction.getRawValue() != null
              && !correction.getRawValue().equals(seenRaw);
      outcomes.add(
          found(
              kind,
              record,
              correction,
              seenRaw,
              true,
              changed ? P4kReviewReason.CORRECTION_RAW_CHANGED : null,
              report));
    }
    return (P4kRecord) corrected;
  }

  /**
   * Tells whether every value a correction changes can be computed from what the catalogue states
   * and the corrections give.
   *
   * @param record the record as the export lists it
   * @param next the record with the correction and those before it
   * @param steps the corrections before it
   * @param applied the correction
   * @return {@code false} when a further source of such a value cannot be read
   */
  private static boolean settles(
      @NotNull P4kRecord record,
      @NotNull Record next,
      @NotNull List<P4kRecordCorrections.Step> steps,
      @NotNull P4kRecordCorrections.Step applied) {
    List<P4kRecordCorrections.Step> all = new ArrayList<>(steps);
    all.add(applied);
    return P4kUnreadStats.settled(
        (P4kRecord) next, new P4kRecordCorrections(record, all, Map.of()), applied.place());
  }

  /**
   * Resolves what a correction reaches in its record as the export lists it.
   *
   * @param kind the kind
   * @param record the record
   * @param correction the correction
   * @return the plan; its target is {@code null} when the correction reaches nothing or empties a
   *     list entry, which only a removal by its index does
   */
  @NotNull
  private Planned plan(
      @NotNull P4kKind kind, @NotNull P4kRecord record, @NotNull P4kCorrection correction) {
    P4kCorrectionPath path = correction.path();
    Integer index = correction.getListIndex();
    try {
      P4kRecordPaths.Target target = values.target(kind, path, index);
      P4kRecordPaths.Located located = P4kRecordPaths.read((Record) record, path, index);
      Object value = values.read(correction.getCorrectedValue(), target.type());
      return located == null || (value == null && index == null && path.endsAtEntry())
          ? Planned.missing(correction, path, index)
          : new Planned(correction, path, index, target, located.value(), value);
    } catch (IllegalArgumentException _) {
      return Planned.missing(correction, path, index);
    }
  }

  /**
   * Records what a correction did and, with a reason, its review case.
   *
   * @param kind the kind
   * @param record the record
   * @param correction the correction
   * @param seenRaw the raw value as JSON, or {@code null}
   * @param applied whether the run replaced the value
   * @param reason the review reason, or {@code null}
   * @param report receives the case's report row
   * @return the outcome
   */
  @NotNull
  private static Outcome found(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull P4kCorrection correction,
      @Nullable String seenRaw,
      boolean applied,
      @Nullable P4kReviewReason reason,
      @NotNull List<ReportRow> report) {
    UUID caseGuid = reason == null ? null : caseGuid(correction, reason, seenRaw);
    if (caseGuid != null) {
      report.add(
          new ReportRow(
              kind, new P4kCorrectionCaseRecord(caseGuid, record), null, null, null, reason));
    }
    return new Outcome(correction, record, seenRaw, applied, reason, caseGuid);
  }

  /**
   * Derives the GUID of a correction's case: one per correction, reason and raw value, so a raw
   * value that changes again opens a case anew.
   *
   * @param correction the correction
   * @param reason the reason
   * @param seenRaw the raw value as JSON, or {@code null}
   * @return the name-based case GUID
   */
  @NotNull
  static UUID caseGuid(
      @NotNull P4kCorrection correction,
      @NotNull P4kReviewReason reason,
      @Nullable String seenRaw) {
    return P4kRunResolvedCases.caseGuid(
        CASE_KEY_PREFIX + correction.getId() + ":" + reason.name() + ":" + seenRaw);
  }

  /**
   * Names a correction's field in a report row: the path and, for a list entry, its index.
   *
   * @param correction the correction
   * @return the field text
   */
  @NotNull
  static String field(@NotNull P4kCorrection correction) {
    return correction.getListIndex() == null
        ? correction.getFieldPath()
        : correction.getFieldPath() + "[" + correction.getListIndex() + "]";
  }

  /**
   * The address a correction replaces, without its source.
   *
   * @param kind the kind
   * @param recordGuid the record GUID
   * @param fieldPath the path text
   * @param listIndex the list index, or {@code null}
   */
  private record Address(
      @NotNull P4kKind kind,
      @NotNull UUID recordGuid,
      @NotNull String fieldPath,
      @Nullable Integer listIndex) {

    /**
     * Reads a correction's address.
     *
     * @param correction the correction
     * @return the address
     */
    @NotNull
    static Address of(@NotNull P4kCorrection correction) {
      return new Address(
          correction.getKind(),
          correction.getRecordGuid(),
          correction.getFieldPath(),
          correction.getListIndex());
    }
  }

  /**
   * What a correction reaches in its record before the overlay changes it.
   *
   * @param correction the correction
   * @param path its parsed path
   * @param index its list index, or {@code null}
   * @param target the value's type, {@code null} when the correction reaches nothing
   * @param raw the raw value
   * @param value the corrected value
   */
  private record Planned(
      @NotNull P4kCorrection correction,
      @NotNull P4kCorrectionPath path,
      @Nullable Integer index,
      P4kRecordPaths.@Nullable Target target,
      @Nullable Object raw,
      @Nullable Object value) {

    /**
     * Plans a correction that reaches nothing.
     *
     * @param correction the correction
     * @param path its path
     * @param index its list index
     * @return the plan
     */
    @NotNull
    static Planned missing(
        @NotNull P4kCorrection correction,
        @NotNull P4kCorrectionPath path,
        @Nullable Integer index) {
      return new Planned(correction, path, index, null, null, null);
    }

    /**
     * Tells whether the correction removes a list entry: a {@code null} value at a list index.
     *
     * @return {@code true} for a removal
     */
    boolean removal() {
      return target != null && index != null && value == null;
    }

    /**
     * Tells whether the correction is about an internal game text, which no report shows.
     *
     * @return {@code true} for a game text other than a display name
     */
    boolean gameText() {
      return target != null && target.gameText();
    }

    /**
     * Applies the correction to its record.
     *
     * @param record the record with the corrections before this one
     * @return the corrected record, or {@code null} when the correction reaches nothing in it or
     *     the record cannot hold the value
     */
    @Nullable
    Record applyTo(@NotNull Record record) {
      if (target == null || P4kRecordPaths.read(record, path, index) == null) {
        return null;
      }
      try {
        return removal()
            ? P4kRecordPaths.remove(record, path, Objects.requireNonNull(index))
            : P4kRecordPaths.replace(record, path, index, value);
      } catch (IllegalArgumentException _) {
        return null;
      }
    }
  }
}
