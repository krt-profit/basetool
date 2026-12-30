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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads the corrections whose corrected value the catalogue holds now, for the exchange's
 * correction markers (REQ-CATX-015): live, applied by an APPLY that saw a raw value other than the
 * corrected one, and the curator's where a curator and scmdb correct the same address. A correction
 * of a game text is never read out.
 */
@Service
@RequiredArgsConstructor
class CatalogueCorrectionReaderService implements CatalogueCorrectionReader {

  /** Orders a record's corrections by path, then index, then source. */
  private static final Comparator<P4kCorrection> BY_ADDRESS =
      Comparator.comparing(P4kCorrection::getFieldPath)
          .thenComparing(
              P4kCorrection::getListIndex, Comparator.nullsFirst(Comparator.naturalOrder()))
          .thenComparing(P4kCorrection::getSource);

  private final P4kCorrectionRepository corrections;
  private final P4kImportRunRepository runs;
  private final P4kCorrectionValues values;
  private final ObjectMapper objectMapper;

  @NotNull
  @Unmodifiable
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, List<CatalogueCorrection>> appliedCorrections(@NotNull Kind kind) {
    List<P4kCorrection> live = corrections.findExchangeCandidates(p4kKind(kind));
    List<P4kCorrection> applied = applied(live);
    return byRecord(applied, builds(applied));
  }

  /**
   * Reads the markers of a catalogue page without loading the builds used only by the exchange.
   *
   * @param live live candidates of one kind
   * @return the effective markers by export GUID
   */
  @NotNull
  @Unmodifiable
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<UUID, List<CatalogueCorrection>> pageCorrections(@NotNull List<P4kCorrection> live) {
    return byRecord(applied(live), Map.of());
  }

  @NotNull
  @Unmodifiable
  private List<P4kCorrection> applied(@NotNull List<P4kCorrection> live) {
    Set<Address> curated = new HashSet<>();
    live.stream()
        .filter(correction -> correction.getSource() == P4kCorrectionSource.CURATOR)
        .forEach(correction -> curated.add(Address.of(correction)));
    return live.stream()
        .filter(correction ->
            correction.getSource() == P4kCorrectionSource.CURATOR
                || !curated.contains(Address.of(correction)))
        .filter(CatalogueCorrectionReaderService::replacesItsRawValue)
        .filter(this::reachesNoGameText)
        .sorted(BY_ADDRESS)
        .toList();
  }

  @NotNull
  @Unmodifiable
  private Map<UUID, List<CatalogueCorrection>> byRecord(
      @NotNull List<P4kCorrection> applied, @NotNull Map<UUID, CatalogueCorrection.Build> builds) {
    Map<UUID, List<CatalogueCorrection>> byRecord = new HashMap<>();
    for (P4kCorrection correction : applied) {
      JsonNode raw =
          objectMapper.readTree(Objects.requireNonNull(correction.getLastSeenRawValue()));
      if (raw.isValueNode()) {
        byRecord
            .computeIfAbsent(correction.getRecordGuid(), _ -> new ArrayList<>())
            .add(marker(correction, raw, builds.get(correction.getLastAppliedRunId())));
      }
    }
    return byRecord.entrySet().stream()
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> List.copyOf(e.getValue())));
  }

  /**
   * Maps an exchange kind to the P4K kind of its records.
   *
   * @param kind the exchange kind
   * @return the P4K kind
   */
  @NotNull
  private static P4kKind p4kKind(@NotNull Kind kind) {
    return switch (kind) {
      case MANUFACTURER -> P4kKind.MANUFACTURER;
      case ITEM -> P4kKind.ITEM;
      case BLUEPRINT -> P4kKind.BLUEPRINT;
      case BLUEPRINT_POOL -> P4kKind.BLUEPRINT_POOL;
      case COMMODITY -> P4kKind.COMMODITY;
      case RESOURCE_GROUP -> P4kKind.RESOURCE_GROUP;
      case RESOURCE_TYPE -> P4kKind.RESOURCE_TYPE;
      case CONTRACT -> P4kKind.CONTRACT;
      case CONTRACT_SCENARIO -> P4kKind.CONTRACT_SCENARIO;
      case FACTION_REPUTATION -> P4kKind.FACTION_REPUTATION;
      case REPUTATION_SCOPE -> P4kKind.REPUTATION_SCOPE;
      case REPUTATION_STANDING -> P4kKind.REPUTATION_STANDING;
      case GAME_FACTION -> P4kKind.GAME_FACTION;
      case SHIP -> P4kKind.SHIP;
      case STARMAP_OBJECT -> P4kKind.STARMAP_OBJECT;
      case SHOP -> P4kKind.SHOP;
    };
  }

  /**
   * Tells whether the latest applying run replaced a raw value: it reached the path and the export
   * did not already carry the corrected value.
   *
   * @param correction the correction
   * @return {@code true} when the held value is the corrected one
   */
  private static boolean replacesItsRawValue(@NotNull P4kCorrection correction) {
    String seen = correction.getLastSeenRawValue();
    return !correction.isReplacementPending()
        && seen != null
        && !seen.equals(correction.getCorrectedValue());
  }

  /**
   * Tells whether a correction's address reaches a value other than a game text: a corrected game
   * text never leaves the Basetool (REQ-XCH-050), and an address the record model no longer
   * resolves is not marked.
   *
   * @param correction the correction
   * @return {@code true} when the correction may be marked
   */
  private boolean reachesNoGameText(@NotNull P4kCorrection correction) {
    try {
      return !values
          .target(
              correction.getKind(),
              P4kCorrectionPath.parse(correction.getFieldPath()),
              correction.getListIndex())
          .gameText();
    } catch (IllegalArgumentException _) {
      return false;
    }
  }

  /**
   * Reads the build of every run that last applied one of the corrections.
   *
   * @param applied the corrections
   * @return the builds by run id
   */
  @NotNull
  private Map<UUID, CatalogueCorrection.Build> builds(@NotNull List<P4kCorrection> applied) {
    Set<UUID> runIds =
        applied.stream()
            .map(P4kCorrection::getLastAppliedRunId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    Map<UUID, CatalogueCorrection.Build> builds = new HashMap<>();
    if (runIds.isEmpty()) {
      return builds;
    }
    for (P4kImportRun run : runs.findAllById(runIds)) {
      builds.put(
          run.getId(), new CatalogueCorrection.Build(run.getBuildVersion(), run.getChangeNumber()));
    }
    return builds;
  }

  /**
   * Builds the marker of one correction.
   *
   * @param correction the correction
   * @param raw the raw value the latest applying run saw
   * @param build the build of that run, or {@code null} when it is unknown
   * @return the marker, without the author
   */
  @NotNull
  private static CatalogueCorrection marker(
      @NotNull P4kCorrection correction,
      @NotNull JsonNode raw,
      @Nullable CatalogueCorrection.Build build) {
    boolean curator = correction.getSource() == P4kCorrectionSource.CURATOR;
    boolean rawChanged =
        curator
            && correction.getRawValue() != null
            && !correction.getRawValue().equals(correction.getLastSeenRawValue());
    return new CatalogueCorrection(
        correction.getFieldPath(),
        Objects.requireNonNullElse(correction.getPlacementPath(), correction.getFieldPath()),
        correction.getListIndex(),
        raw,
        correction.getCreatedAt(),
        rawChanged ? CatalogueCorrection.State.RAW_CHANGED : CatalogueCorrection.State.ACTIVE,
        curator ? CatalogueCorrection.Source.CURATOR : CatalogueCorrection.Source.SCMDB,
        correction.getReasonDe(),
        correction.getReasonEn(),
        correction.getEvidenceUrl(),
        build);
  }

  /**
   * The address of a correction within its kind.
   *
   * @param record the record GUID
   * @param path the field path
   * @param index the list index, or {@code null}
   */
  private record Address(@NotNull UUID record, @NotNull String path, @Nullable Integer index) {

    /**
     * Reads a correction's address.
     *
     * @param correction the correction
     * @return its address
     */
    @NotNull
    static Address of(@NotNull P4kCorrection correction) {
      return new Address(
          correction.getRecordGuid(), correction.getFieldPath(), correction.getListIndex());
    }
  }
}
