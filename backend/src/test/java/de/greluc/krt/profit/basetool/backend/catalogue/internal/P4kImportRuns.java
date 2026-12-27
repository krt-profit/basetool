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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCompression;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.assertj.core.api.Assertions;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Pageable;

/**
 * Runs P4K APPLYs and previews in the integration tests the way the job runner does: from a stored
 * (compressed) payload, under an APPLY job row.
 *
 * <p>The tests apply one fixture Build several times on purpose, so {@link #apply(byte[], boolean)}
 * and {@link #apply(byte[], boolean, boolean)} carry the re-apply override of REQ-P4K-107; a run
 * without it goes through {@link #apply(byte[], P4kApplyChoices)}.
 *
 * @param service the import service
 * @param jobRepository the job repository, for the APPLY job each run references
 */
record P4kImportRuns(
    @NotNull P4kImportService service, @NotNull P4kImportJobRepository jobRepository) {

  /** A point in time as a report value holds it. */
  private static final Pattern TIME = Pattern.compile("\\d{4}-\\d\\d-\\d\\dT[\\d:.]+Z");

  /** The administrator every test run is uploaded by. */
  static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a4d1");

  /**
   * Applies a catalogue, also when the newest applied run carries its Build.
   *
   * @param plain the plain catalogue JSON
   * @param createItemsAndShips the run's checkbox
   * @return the result
   */
  @NotNull
  P4kImportResultDto apply(byte @NotNull [] plain, boolean createItemsAndShips) {
    return apply(plain, createItemsAndShips, false);
  }

  /**
   * Applies a catalogue with the mass-guard choice, also when the newest applied run carries its
   * Build; with the box it applies a preview of right before.
   *
   * @param plain the plain catalogue JSON
   * @param createItemsAndShips the run's checkbox
   * @param overrideMassGuard the "apply marking anyway" box
   * @return the result
   */
  @NotNull
  P4kImportResultDto apply(
      byte @NotNull [] plain, boolean createItemsAndShips, boolean overrideMassGuard) {
    return apply(plain, new P4kApplyChoices(createItemsAndShips, overrideMassGuard, true));
  }

  /**
   * Applies a catalogue with the admin's choices; with the mass-guard box it applies a preview of
   * right before.
   *
   * @param plain the plain catalogue JSON
   * @param choices the boxes the admin ticked
   * @return the result
   */
  @NotNull
  P4kImportResultDto apply(byte @NotNull [] plain, @NotNull P4kApplyChoices choices) {
    return apply(plain, choices, choices.overrideMassGuard() ? preview(plain) : null);
  }

  /**
   * Applies an earlier preview with the mass-guard box, also when the newest applied run carries
   * its Build.
   *
   * @param plain the plain catalogue JSON
   * @param preview the result the admin saw, or {@code null} when it cannot be read any more
   * @return the result
   */
  @NotNull
  P4kImportResultDto applyShown(byte @NotNull [] plain, @Nullable P4kImportResultDto preview) {
    return apply(plain, new P4kApplyChoices(true, true, true), preview);
  }

  @NotNull
  private P4kImportResultDto apply(
      byte @NotNull [] plain,
      @NotNull P4kApplyChoices choices,
      @Nullable P4kImportResultDto preview) {
    P4kImportJob job = new P4kImportJob();
    job.setKind(P4kImportJobKind.APPLY);
    job.setStatus(P4kImportJobStatus.RUNNING);
    job.setCreatedBy(ADMIN);
    jobRepository.save(job);
    return service.applyImport(
        P4kCompression.toStoredPayload(plain),
        new P4kImportService.P4kApplyRequest(job.getId(), ADMIN, choices, preview));
  }

  /**
   * Previews a catalogue.
   *
   * @param plain the plain catalogue JSON
   * @return the result
   */
  @NotNull
  P4kImportResultDto preview(byte @NotNull [] plain) {
    return previewWithReport(plain).result();
  }

  /**
   * Previews a catalogue and keeps the report it computed.
   *
   * @param plain the plain catalogue JSON
   * @return the result and the report rows
   */
  @NotNull
  P4kImportService.P4kPreview previewWithReport(byte @NotNull [] plain) {
    return service.previewImport(P4kCompression.toStoredPayload(plain));
  }

  /**
   * Reads the whole stored report of an applied run through the page query the admin page uses.
   *
   * @param changeRepository the report repository
   * @param runId the run
   * @return the run's report rows in the order the run found them
   */
  @NotNull
  static List<P4kImportChange> report(
      @NotNull P4kImportChangeRepository changeRepository, @NotNull UUID runId) {
    return changeRepository.findPage(runId, null, null, Pageable.unpaged()).getContent();
  }

  /**
   * Reads the report rows of the skipped sweeps of one table.
   *
   * @param changes report rows of a preview or an APPLY
   * @param kind the kind the table belongs to
   * @param table the table's name in the report
   * @return the outcome and the rows it would have removed, one tuple per row
   */
  @NotNull
  static List<Tuple> skippedSweeps(
      @NotNull List<P4kImportChange> changes, @NotNull P4kKind kind, @NotNull String table) {
    return changes.stream()
        .filter(change -> change.getChangeType() == P4kChangeType.SWEEP_SKIPPED)
        .filter(change -> change.getKind() == kind && table.equals(change.getClassName()))
        .map(change -> Assertions.tuple(change.getFieldName(), change.getNewValue()))
        .toList();
  }

  /**
   * Describes the report rows of one kind by their change type, class name and column, so a
   * preview's report compares with the stored report of an APPLY.
   *
   * @param changes report rows of a preview or an APPLY
   * @param kind the kind
   * @return one {@code "TYPE className[ column]"} line per row of the kind, in report order
   */
  @NotNull
  static List<String> lines(@NotNull List<P4kImportChange> changes, @NotNull P4kKind kind) {
    return changes.stream()
        .filter(change -> change.getKind() == kind)
        .map(change ->
            change.getChangeType()
                + " "
                + change.getClassName()
                + (change.getFieldName() == null ? "" : " " + change.getFieldName()))
        .toList();
  }

  /**
   * Describes report rows in full: the kind, change type, class name, column, name, GUID, match key
   * and both values, so a preview's report compares with the stored report of an APPLY. A point in
   * time reads as one, whatever it is.
   *
   * @param changes report rows of a preview or an APPLY
   * @return one line per row, in report order
   */
  @NotNull
  static List<String> rows(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .map(change ->
            "%s %s %s %s [%s, %s, %s, live elsewhere: %s]: %s -> %s"
                .formatted(
                    change.getKind(),
                    change.getChangeType(),
                    change.getClassName(),
                    change.getFieldName(),
                    change.getNameEn(),
                    change.getGuid(),
                    change.getMatchKey(),
                    change.isStillLiveElsewhere(),
                    change.getOldValue(),
                    change.getNewValue()))
        .map(line -> TIME.matcher(line).replaceAll("<time>"))
        .toList();
  }

  /**
   * Asserts that a preview and its APPLY report the same rows of a kind, with the same values.
   *
   * @param previewed the preview's report rows
   * @param applied the stored report rows of the APPLY
   * @param kind the kind
   */
  static void assertAlike(
      @NotNull List<P4kImportChange> previewed,
      @NotNull List<P4kImportChange> applied,
      @NotNull P4kKind kind) {
    Assertions.assertThat(rows(ofKind(previewed, kind)))
        .as("%s rows", kind)
        .containsExactlyInAnyOrderElementsOf(rows(ofKind(applied, kind)));
  }

  @NotNull
  private static List<P4kImportChange> ofKind(
      @NotNull List<P4kImportChange> changes, @NotNull P4kKind kind) {
    return changes.stream().filter(change -> change.getKind() == kind).toList();
  }
}
