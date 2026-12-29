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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRecordLists;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRunResolvedCases;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kPlannedCorrection.Observation;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
  private final P4kRecordLists recordLists;

  /** The effect of one correction on the value stored by an import. */
  public enum Effect {
    /** The step could not be applied or the source already stated its value. */
    UNCHANGED,
    /** A later step replaced or removed the same target. */
    SUPERSEDED,
    /** The change contributes to the final record. */
    EFFECTIVE
  }

  /**
   * What one correction did in a run.
   *
   * @param correction the correction
   * @param record the record it addresses as the export lists it
   * @param seenRaw the raw value as JSON, {@code null} when the path reaches nothing
   * @param placementPath the final path of a selected field, otherwise {@code null}
   * @param effect how the change contributed to the final record
   * @param reason the review reason the run found, or {@code null}
   * @param caseGuid the GUID of that case, or {@code null}
   */
  public record Outcome(
      @NotNull P4kCorrection correction,
      @NotNull P4kRecord record,
      @Nullable String seenRaw,
      @Nullable String placementPath,
      @NotNull Effect effect,
      @Nullable P4kReviewReason reason,
      @Nullable UUID caseGuid) {

    /**
     * Tells whether the import applied the step, including an intermediate replacement.
     *
     * @return whether the import report includes the step
     */
    public boolean applied() {
      return effect != Effect.UNCHANGED;
    }
  }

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
    for (P4kCorrection correction : repository.findByLiftedAtIsNullOrderByCreatedAtAscIdAsc()) {
      byRecord
          .computeIfAbsent(correction.getKind(), _ -> new HashMap<>())
          .computeIfAbsent(correction.getRecordGuid(), _ -> new ArrayList<>())
          .add(correction);
    }
    List<Outcome> outcomes = new ArrayList<>();
    List<ReportRow> report = new ArrayList<>();
    Map<UUID, UUID> caseCorrections = new HashMap<>();
    Map<P4kKind, Map<UUID, P4kRecordCorrections>> applied = new EnumMap<>(P4kKind.class);
    P4kRecordLists.OfCatalogue lists = recordLists.of(raw);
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
                var planned = plan(kind, corrections);
                var laid =
                    lay(kind, record, planned, lists.of(record), resting, report, caseCorrections);
                reportSteps(kind, record, planned, laid, outcomes, report);
                applied
                    .computeIfAbsent(kind, _ -> new HashMap<>())
                    .put(guid, laid.forReconcilers());
                return laid.corrected();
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
   * Lays the corrections in order, excluding scmdb steps displaced by curators (REQ-P4K-098).
   *
   * @param kind the kind
   * @param record the record as the export lists it
   * @param planned the record's corrections, from which the displaced steps are removed
   * @param lists the record's lists
   * @param resting receives the displaced steps
   * @param report receives the case rows
   * @param caseCorrections receives the correction of each case
   * @return the corrections of the record after source precedence
   */
  @NotNull
  private static P4kLaidCorrections lay(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull List<P4kPlannedCorrection> planned,
      @NotNull List<P4kRecordLists.RecordList> lists,
      @NotNull List<P4kCorrection> resting,
      @NotNull List<ReportRow> report,
      @NotNull Map<UUID, UUID> caseCorrections) {
    var laid = P4kLaidCorrections.of(record, lists, planned);
    var displaced = overrides(planned, laid);
    if (displaced.isEmpty()) {
      return laid;
    }
    for (var entry : displaced.entrySet()) {
      P4kCorrection scmdb = entry.getKey();
      P4kCorrection correction = entry.getValue();
      resting.add(scmdb);
      if (scmdb.getCorrectedValue().equals(correction.getCorrectedValue())) {
        continue;
      }
      UUID caseGuid =
          caseGuid(correction, P4kReviewReason.SCMDB_CURATOR_DIFFERS, scmdb.getCorrectedValue());
      report.add(ReportRow.finding(kind, record, caseGuid, P4kReviewReason.SCMDB_CURATOR_DIFFERS));
      caseCorrections.put(caseGuid, correction.getId());
    }
    planned.removeIf(step -> displaced.containsKey(step.correction()));
    Set<P4kCorrection> winners = Set.copyOf(displaced.values());
    planned.replaceAll(step ->
        winners.contains(step.correction()) ? replayWinner(step, laid.observation(step)) : step);
    return P4kLaidCorrections.of(record, lists, planned);
  }

  /**
   * Keeps the resolved field when the curator selected it by the displaced scmdb value.
   *
   * @param step the curator's correction with its declared path
   * @param observation the original export entry, or {@code null} for an unreached field
   * @return the plan for replay, retaining the declared address on the correction
   */
  @NotNull
  private static P4kPlannedCorrection replayWinner(
      @NotNull P4kPlannedCorrection step, @Nullable Observation observation) {
    if (observation == null || step.index() != null || step.path().equals(observation.address())) {
      return step;
    }
    return new P4kPlannedCorrection(
        step.correction(), observation.address(), null, step.target(), step.value());
  }

  /**
   * Matches a curator's and scmdb's corrections by declared address or resolved export entry.
   *
   * @param planned the corrections of one record in application order
   * @param laid the record with every source applied
   * @return each displaced scmdb correction and the curator's correction that wins
   */
  @NotNull
  private static Map<P4kCorrection, P4kCorrection> overrides(
      @NotNull List<P4kPlannedCorrection> planned, @NotNull P4kLaidCorrections laid) {
    if (planned.size() < 2
        || planned.stream()
            .noneMatch(step -> step.correction().getSource() == P4kCorrectionSource.SCMDB)) {
      return Map.of();
    }
    Map<Address, P4kCorrection> declared = new HashMap<>();
    Map<P4kCorrectionPath, P4kCorrection> reached = new HashMap<>();
    for (var step : planned) {
      if (step.correction().getSource() == P4kCorrectionSource.CURATOR) {
        declared.put(new Address(step.path(), step.index()), step.correction());
        Observation observation = laid.observation(step);
        if (observation != null) {
          reached.put(observation.address(), step.correction());
        }
      }
    }
    Map<P4kCorrection, P4kCorrection> displaced = new LinkedHashMap<>();
    for (var step : planned) {
      if (step.correction().getSource() == P4kCorrectionSource.SCMDB) {
        P4kCorrection curator = declared.get(new Address(step.path(), step.index()));
        Observation observation = laid.observation(step);
        if (curator == null && observation != null) {
          curator = reached.get(observation.address());
        }
        if (curator != null) {
          displaced.put(step.correction(), curator);
        }
      }
    }
    return Collections.unmodifiableMap(displaced);
  }

  /**
   * Orders the record's replacements by creation, then removals by descending index.
   *
   * @param kind the kind
   * @param corrections its corrections
   * @return the mutable plan in application order
   */
  @NotNull
  private List<P4kPlannedCorrection> plan(
      @NotNull P4kKind kind, @NotNull List<P4kCorrection> corrections) {
    List<P4kPlannedCorrection> planned = new ArrayList<>(corrections.size());
    for (P4kCorrection correction : corrections) {
      planned.add(plan(kind, correction));
    }
    planned.sort(
        Comparator.comparing(P4kPlannedCorrection::removal)
            .thenComparingInt(
                (P4kPlannedCorrection p) -> p.removal() ? -Objects.requireNonNull(p.index()) : 0));
    return planned;
  }

  /**
   * Reads the replacement of a typed target before resolving its selectors.
   *
   * @param kind the kind
   * @param correction the correction
   * @return a plan without a target for an invalid path, value or removal
   */
  @NotNull
  private P4kPlannedCorrection plan(@NotNull P4kKind kind, @NotNull P4kCorrection correction) {
    P4kCorrectionPath path = correction.path();
    Integer index = correction.getListIndex();
    try {
      P4kRecordPaths.Target target = values.target(kind, path, index);
      Object value = values.read(correction.getCorrectedValue(), target.type());
      return value == null && index == null && path.endsAtEntry()
          ? P4kPlannedCorrection.missing(correction, path, index)
          : new P4kPlannedCorrection(correction, path, index, target, value);
    } catch (IllegalArgumentException _) {
      return P4kPlannedCorrection.missing(correction, path, index);
    }
  }

  private void reportSteps(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull List<P4kPlannedCorrection> planned,
      @NotNull P4kLaidCorrections laid,
      @NotNull List<Outcome> outcomes,
      @NotNull List<ReportRow> report) {
    for (P4kPlannedCorrection step : planned) {
      P4kCorrection correction = step.correction();
      Observation observation = laid.observation(step);
      if (observation == null) {
        outcomes.add(
            found(
                kind,
                record,
                correction,
                null,
                null,
                Effect.UNCHANGED,
                P4kReviewReason.CORRECTION_TARGET_MISSING,
                report));
        continue;
      }
      String seenRaw = values.write(observation.raw());
      if (!laid.applies(step)) {
        outcomes.add(
            found(
                kind,
                record,
                correction,
                seenRaw,
                null,
                Effect.UNCHANGED,
                P4kReviewReason.CORRECTION_SOURCE_FIXED,
                report));
        continue;
      }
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
              laid.placementPath(step, observation),
              laid.effective(step) ? Effect.EFFECTIVE : Effect.SUPERSEDED,
              changed ? P4kReviewReason.CORRECTION_RAW_CHANGED : null,
              report));
    }
  }

  /**
   * Records what a correction did and, with a reason, its review case.
   *
   * @param kind the kind
   * @param record the record
   * @param correction the correction
   * @param seenRaw the raw value as JSON, or {@code null}
   * @param placementPath the final path of a selected field, otherwise {@code null}
   * @param effect how the change contributed to the final record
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
      @Nullable String placementPath,
      @NotNull Effect effect,
      @Nullable P4kReviewReason reason,
      @NotNull List<ReportRow> report) {
    UUID caseGuid = reason == null ? null : caseGuid(correction, reason, seenRaw);
    if (caseGuid != null) {
      report.add(
          new ReportRow(
              kind, new P4kCorrectionCaseRecord(caseGuid, record), null, null, null, reason));
    }
    return new Outcome(correction, record, seenRaw, placementPath, effect, reason, caseGuid);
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
   * A declared address within one record, independent of its source.
   *
   * @param path the parsed field path
   * @param listIndex the list index, or {@code null}
   */
  private record Address(@NotNull P4kCorrectionPath path, @Nullable Integer listIndex) {}
}
