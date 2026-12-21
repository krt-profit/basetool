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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRunResolvedCases;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionAudit;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionOverlay;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Follows the applied scmdb set at an APPLY (REQ-P4K-098, REQ-P4K-099): maps it onto the parsed
 * export before the corrections overlay runs, makes, changes and lifts the scmdb corrections to
 * match, skips the disabled addresses, and returns the review findings of the entries that map onto
 * nothing and of the disabled addresses scmdb names a new value for. An scmdb correction whose
 * record the export does not list rests.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScmdbCorrections {

  /** The longest scmdb note an scmdb correction keeps as its English reason. */
  static final int MAX_NOTE_LENGTH = 2_000;

  /** The prefix of an unmapped entry's case key. */
  private static final String UNMAPPED_KEY = "scmdb:unmapped:";

  /** The prefix of a changed disabled address's case key. */
  private static final String DISABLED_KEY = "scmdb:disabled:";

  private final ScmdbStateRepository stateRepository;
  private final ScmdbDisableRepository disableRepository;
  private final P4kCorrectionRepository correctionRepository;
  private final P4kImportRunRepository runRepository;
  private final ManufacturerRepository manufacturerRepository;
  private final ScmdbMapper mapper;
  private final AuditRecorder auditRecorder;

  /**
   * Brings the scmdb corrections in line with the applied set, inside the APPLY's transaction.
   *
   * @param raw the export as the reader parsed it
   * @return the review findings, each made by {@link P4kCorrectionOverlay.ReportRow#finding}
   */
  @Transactional(propagation = Propagation.MANDATORY)
  @NotNull
  public List<P4kCorrectionOverlay.ReportRow> follow(@NotNull P4kCatalogue raw) {
    ScmdbIssues issues = appliedSet();
    if (issues == null) {
      return new ArrayList<>();
    }
    ScmdbMapping mapping = mapper.map(issues, raw, manufacturerNames());
    Map<Address, ScmdbDisable> disabled = new HashMap<>();
    for (ScmdbDisable disable : disableRepository.findAll()) {
      disabled.put(Address.of(disable), disable);
    }
    Map<Address, P4kCorrection> live = new HashMap<>();
    for (P4kCorrection correction :
        correctionRepository.findBySourceAndLiftedAtIsNull(P4kCorrectionSource.SCMDB)) {
      live.put(Address.of(correction), correction);
    }
    List<P4kCorrectionOverlay.ReportRow> findings = new ArrayList<>();
    Set<Address> wanted = new HashSet<>();
    Instant now = Instant.now();
    UUID lastRun =
        runRepository.findFirstByOrderByAppliedAtDesc().map(P4kImportRun::getId).orElse(null);
    for (ScmdbMapping.Target target : mapping.targets()) {
      Address address = Address.of(target);
      ScmdbDisable disable = disabled.get(address);
      if (disable != null) {
        if (!disable.getExpectedValue().equals(target.value())) {
          findings.add(
              finding(
                  target.kind(),
                  target.record(),
                  DISABLED_KEY + disable.getId() + ":" + target.value(),
                  P4kReviewReason.SCMDB_DISABLED_CHANGED));
        }
        continue;
      }
      if (!wanted.add(address)) {
        continue;
      }
      P4kCorrection held = live.get(address);
      if (held == null) {
        create(target, lastRun);
      } else {
        change(held, target);
      }
    }
    for (ScmdbMapping.Unmapped entry : mapping.unmapped()) {
      findings.add(
          finding(
              entry.kind(),
              entry.record(),
              UNMAPPED_KEY
                  + entry.entry().section()
                  + ":"
                  + entry.entry().guid()
                  + ":"
                  + entry.entry().expected(),
              P4kReviewReason.SCMDB_ENTRY_UNMAPPED));
    }
    Map<P4kKind, Set<UUID>> present = present(raw);
    for (Map.Entry<Address, P4kCorrection> held : live.entrySet()) {
      Address address = held.getKey();
      if (!wanted.contains(address)
          && present.getOrDefault(address.kind(), Set.of()).contains(address.recordGuid())) {
        lift(held.getValue(), now);
      }
    }
    return findings;
  }

  /**
   * Reads the applied set.
   *
   * @return the set, {@code null} before the first set or when the stored set no longer decodes
   */
  @Nullable
  private ScmdbIssues appliedSet() {
    String json =
        stateRepository.findByChannel(ScmdbState.LIVE).map(ScmdbState::getSetJson).orElse(null);
    if (json == null) {
      return null;
    }
    try {
      return ScmdbIssues.read(json);
    } catch (ScmdbReadException e) {
      log.warn("The stored scmdb set does not decode; the APPLY leaves the scmdb corrections.", e);
      return null;
    }
  }

  /**
   * Reads the names of the manufacturer rows that hold a P4K GUID.
   *
   * @return the names by GUID
   */
  @NotNull
  private Map<UUID, String> manufacturerNames() {
    Map<UUID, String> names = new HashMap<>();
    for (ManufacturerRepository.IdentityRef row : manufacturerRepository.findIdentityRefs()) {
      UUID guid = row.getP4kUuid();
      if (guid != null) {
        names.put(guid, row.getName());
      }
    }
    return names;
  }

  /**
   * Makes an scmdb correction.
   *
   * @param target the value scmdb names
   * @param lastRun the last applied run, or {@code null}
   */
  private void create(@NotNull ScmdbMapping.Target target, @Nullable UUID lastRun) {
    P4kCorrection correction = new P4kCorrection();
    correction.setKind(target.kind());
    correction.setRecordGuid(target.recordGuid());
    correction.setFieldPath(target.path().text());
    correction.setSource(P4kCorrectionSource.SCMDB);
    correction.setCorrectedValue(target.value());
    correction.setReasonEn(note(target.entry().note()));
    correction.setMadeAgainstRunId(lastRun);
    P4kCorrection saved = correctionRepository.save(correction);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_CORRECTION_CREATED,
        saved.getId(),
        P4kCorrectionAudit.subject(saved),
        null,
        P4kCorrectionAudit.details(saved));
  }

  /**
   * Changes an scmdb correction whose value or note scmdb changed.
   *
   * @param correction the live scmdb correction
   * @param target the value scmdb names now
   */
  private void change(@NotNull P4kCorrection correction, @NotNull ScmdbMapping.Target target) {
    String note = note(target.entry().note());
    List<String> changed = new ArrayList<>(2);
    if (!target.value().equals(correction.getCorrectedValue())) {
      changed.add("correctedValue");
    }
    if (!Objects.equals(note, correction.getReasonEn())) {
      changed.add("reasonEn");
    }
    if (changed.isEmpty()) {
      return;
    }
    correction.setCorrectedValue(target.value());
    correction.setReasonEn(note);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_CORRECTION_CHANGED,
        correction.getId(),
        P4kCorrectionAudit.subject(correction),
        null,
        P4kCorrectionAudit.details(correction).with("changed", String.join(",", changed)));
  }

  /**
   * Lifts an scmdb correction scmdb no longer names, or whose address a curator disabled.
   *
   * @param correction the live scmdb correction
   * @param now the lift time
   */
  private void lift(@NotNull P4kCorrection correction, @NotNull Instant now) {
    correction.setLiftedAt(now);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_CORRECTION_LIFTED,
        correction.getId(),
        P4kCorrectionAudit.subject(correction),
        null,
        P4kCorrectionAudit.details(correction));
  }

  /**
   * Makes a finding's report row.
   *
   * @param kind the record's kind
   * @param record the record
   * @param key the case's stable key
   * @param reason the reason
   * @return the row
   */
  @NotNull
  private static P4kCorrectionOverlay.ReportRow finding(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull String key,
      @NotNull P4kReviewReason reason) {
    return P4kCorrectionOverlay.ReportRow.finding(
        kind, record, P4kRunResolvedCases.caseGuid(key), reason);
  }

  /**
   * Brings scmdb's note onto one line of at most {@value #MAX_NOTE_LENGTH} characters.
   *
   * @param note the note, or {@code null}
   * @return the line, {@code null} for no note
   */
  @Nullable
  static String note(@Nullable String note) {
    if (note == null) {
      return null;
    }
    String line = note.strip().replaceAll("\\s+", " ");
    if (line.isEmpty()) {
      return null;
    }
    if (line.length() <= MAX_NOTE_LENGTH) {
      return line;
    }
    int end =
        Character.isHighSurrogate(line.charAt(MAX_NOTE_LENGTH - 1))
            ? MAX_NOTE_LENGTH - 1
            : MAX_NOTE_LENGTH;
    return line.substring(0, end).stripTrailing();
  }

  /**
   * Collects the GUIDs of the export's items and blueprints.
   *
   * @param raw the export
   * @return the GUIDs per kind
   */
  @NotNull
  private static Map<P4kKind, Set<UUID>> present(@NotNull P4kCatalogue raw) {
    Map<P4kKind, Set<UUID>> present = new HashMap<>();
    for (P4kKind kind : List.of(P4kKind.ITEM, P4kKind.BLUEPRINT)) {
      Set<UUID> guids = new HashSet<>();
      for (P4kRecord record : raw.records(kind)) {
        UUID guid = record.parsedGuid();
        if (guid != null) {
          guids.add(guid);
        }
      }
      present.put(kind, guids);
    }
    return present;
  }

  /**
   * An address scmdb names: an scmdb correction has no list index.
   *
   * @param kind the kind
   * @param recordGuid the record GUID
   * @param fieldPath the path text
   */
  private record Address(
      @NotNull P4kKind kind, @NotNull UUID recordGuid, @NotNull String fieldPath) {

    /**
     * Reads a target's address.
     *
     * @param target the target
     * @return the address
     */
    @NotNull
    static Address of(@NotNull ScmdbMapping.Target target) {
      return new Address(target.kind(), target.recordGuid(), target.path().text());
    }

    /**
     * Reads a correction's address.
     *
     * @param correction the correction
     * @return the address
     */
    @NotNull
    static Address of(@NotNull P4kCorrection correction) {
      return new Address(
          correction.getKind(), correction.getRecordGuid(), correction.getFieldPath());
    }

    /**
     * Reads a disable's address.
     *
     * @param disable the disable
     * @return the address
     */
    @NotNull
    static Address of(@NotNull ScmdbDisable disable) {
      return new Address(disable.getKind(), disable.getRecordGuid(), disable.getFieldPath());
    }
  }
}
