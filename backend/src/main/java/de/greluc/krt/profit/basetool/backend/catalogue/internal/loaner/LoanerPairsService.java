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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the tab „Paare" of the page „Loaner-Matrix" (REQ-HANGAR-038, REQ-HANGAR-040): every concept
 * ship and every type an override names as granting, each with the pairs the applied revision names
 * for it and its overridden pairs, their source, setting and flags. The waiting revision, read
 * through the current mappings, tells which switched-off pairs it no longer names, a pair an open
 * text of it may still name excepted.
 */
@Service
@RequiredArgsConstructor
public class LoanerPairsService {

  private final LoanerMatrixStates states;
  private final LoanerPairOverrideRepository overrides;
  private final ShipTypeRepository shipTypes;
  private final LoanerMatrixRevisionRepository revisions;
  private final LoanerMatrixTextRepository texts;

  /**
   * Reads every granting type with its pairs.
   *
   * @return the tab's content
   */
  @Transactional(readOnly = true)
  public @NotNull LoanerPairsDto pairs() {
    return new LoanerPairsDto(revisions.count(), texts.count(), grantingTypes());
  }

  /**
   * Counts the granting types the tab lists, for the tab's count on every tab of the page.
   *
   * @return how many types the tab lists
   */
  @Transactional(readOnly = true)
  public long grantingTypeCount() {
    return granting(overrides.findAll()).size();
  }

  /**
   * Builds every granting type with its pairs, by name.
   *
   * @return the granting types
   */
  @Transactional(readOnly = true)
  public @NotNull List<LoanerGrantingTypeDto> grantingTypes() {
    List<LoanerPairOverride> stored = overrides.findAll();
    Set<UUID> granting = granting(stored);
    Reading reading = Reading.of(states.current(), stored);
    Set<LoanerPair> listed = new LinkedHashSet<>();
    reading.article().stream()
        .filter(pair -> granting.contains(pair.shipTypeId()))
        .forEach(listed::add);
    stored.stream()
        .filter(override -> override.getSetting().overrides())
        .map(LoanerPairOverride::pair)
        .forEach(listed::add);
    Map<UUID, ShipType> byId = shipTypesNamed(granting, listed);
    return granting.stream()
        .map(byId::get)
        .filter(Objects::nonNull)
        .sorted(Comparator.comparing(ShipType::getName, String.CASE_INSENSITIVE_ORDER))
        .map(type -> grantingType(type, listed, byId, reading))
        .toList();
  }

  /**
   * Reads the pairs of the column „Loaner" on {@code /ship-data} in one batch (REQ-ADMIN-001), the
   * hidden types included: for a member the pairs that grant now, without marks; for an
   * administrator every pair the tab lists, each with its mark.
   *
   * @param withMarks whether the reader is an administrator
   * @return the pairs by granting type, then by loaner, as the tab orders them
   */
  @Transactional(readOnly = true)
  public @NotNull List<ShipTypeLoanerPairDto> shipDataPairs(boolean withMarks) {
    return grantingTypes().stream()
        .flatMap(granting ->
            granting.pairs().stream()
                .filter(pair -> withMarks || pair.grants())
                .map(pair ->
                    new ShipTypeLoanerPairDto(
                        granting.shipType(),
                        pair.loanerType(),
                        withMarks ? LoanerPairMark.of(pair) : null)))
        .toList();
  }

  /**
   * Collects the types the tab lists: every concept ship, and every type an override set to grant
   * or not to grant names as granting.
   *
   * @param stored every stored override
   * @return the granting type ids
   */
  private @NotNull Set<UUID> granting(@NotNull List<LoanerPairOverride> stored) {
    Set<UUID> granting = new LinkedHashSet<>(overrides.findConceptShipIds());
    stored.stream()
        .filter(override -> override.getSetting().overrides())
        .forEach(override -> granting.add(override.getShipTypeId()));
    return granting;
  }

  /**
   * Reads every ship type the tab names, in one query.
   *
   * @param granting the granting types
   * @param listed the listed pairs
   * @return the ship types by id
   */
  private @NotNull Map<UUID, ShipType> shipTypesNamed(
      @NotNull Collection<UUID> granting, @NotNull Collection<LoanerPair> listed) {
    Set<UUID> named = new HashSet<>(granting);
    listed.forEach(pair -> named.add(pair.loanerTypeId()));
    return shipTypes.findAllById(named).stream()
        .collect(Collectors.toMap(ShipType::getId, Function.identity()));
  }

  /**
   * Builds one granting type with its pairs by the loaner's name.
   *
   * @param type the granting type
   * @param listed every listed pair
   * @param byId the named ship types by id
   * @param reading the matrix and the overrides as they stand
   * @return the granting type as the tab shows it
   */
  private static @NotNull LoanerGrantingTypeDto grantingType(
      @NotNull ShipType type,
      @NotNull Collection<LoanerPair> listed,
      @NotNull Map<UUID, ShipType> byId,
      @NotNull Reading reading) {
    List<LoanerPairDto> pairs = new ArrayList<>();
    for (LoanerPair pair : listed) {
      ShipType loaner = byId.get(pair.loanerTypeId());
      if (pair.shipTypeId().equals(type.getId()) && loaner != null) {
        pairs.add(pair(type, loaner, reading));
      }
    }
    pairs.sort(
        Comparator.comparing(pair -> pair.loanerType().name(), String.CASE_INSENSITIVE_ORDER));
    return new LoanerGrantingTypeDto(
        LoanerTypeDto.of(type),
        (int) pairs.stream().filter(LoanerPairDto::grants).count(),
        pairs.stream().anyMatch(pair -> !pair.flags().isEmpty()),
        pairs);
  }

  /**
   * Builds one pair of a granting type.
   *
   * @param shipType the granting type
   * @param loanerType the loaner type
   * @param reading the matrix and the overrides as they stand
   * @return the pair as the tab shows it
   */
  private static @NotNull LoanerPairDto pair(
      @NotNull ShipType shipType, @NotNull ShipType loanerType, @NotNull Reading reading) {
    LoanerPair pair = new LoanerPair(shipType.getId(), loanerType.getId());
    LoanerPairOverride override = reading.overrides().get(pair);
    LoanerPairSetting setting =
        override == null ? LoanerPairSetting.AUTOMATIC : override.getSetting();
    boolean named = reading.article().contains(pair);
    boolean effective =
        setting == LoanerPairSetting.GRANT || (named && setting != LoanerPairSetting.DO_NOT_GRANT);
    List<LoanerPairFlag> flags = new ArrayList<>(settingFlags(setting, named, reading, pair));
    if (effective && !LoanerTargets.qualifies(loanerType)) {
      flags.add(LoanerPairFlag.LOANER_NOT_FLIGHT_READY);
    }
    if (effective && !ConceptShips.isConceptShip(shipType)) {
      flags.add(LoanerPairFlag.GRANTING_NOT_CONCEPT_SHIP);
    }
    return new LoanerPairDto(
        LoanerTypeDto.of(loanerType),
        source(setting),
        setting,
        override == null ? null : override.getVersion(),
        effective && flags.stream().noneMatch(LoanerPairFlag::rests),
        flags);
  }

  /**
   * Flags an override the article covers by now or no longer needs.
   *
   * @param setting the pair's setting
   * @param named whether the applied revision names the pair
   * @param reading the matrix and the overrides as they stand
   * @param pair the granting type and the loaner type of the override
   * @return the override's flags, empty for none
   */
  private static @NotNull @Unmodifiable List<LoanerPairFlag> settingFlags(
      @NotNull LoanerPairSetting setting,
      boolean named,
      @NotNull Reading reading,
      @NotNull LoanerPair pair) {
    return switch (setting) {
      case AUTOMATIC -> List.of();
      case GRANT -> named ? List.of(LoanerPairFlag.COVERED_BY_ARTICLE) : List.of();
      case DO_NOT_GRANT -> {
        if (!named) {
          yield List.of(LoanerPairFlag.NO_LONGER_APPLIES);
        }
        yield reading.waitingDrops(pair)
            ? List.of(LoanerPairFlag.NO_LONGER_APPLIES_AFTER_WAITING)
            : List.of();
      }
    };
  }

  /**
   * Names where a pair comes from.
   *
   * @param setting the pair's setting
   * @return the source the setting stands for
   */
  private static @NotNull LoanerPairSource source(@NotNull LoanerPairSetting setting) {
    return switch (setting) {
      case AUTOMATIC -> LoanerPairSource.ARTICLE;
      case GRANT -> LoanerPairSource.OWN_ENTRY;
      case DO_NOT_GRANT -> LoanerPairSource.SWITCHED_OFF;
    };
  }

  /**
   * The matrix and the overrides one read of the tab judges the pairs against.
   *
   * @param article the pairs the applied revision names
   * @param waiting the waiting revision read through the current mappings, or {@code null} while
   *     none waits
   * @param overrides every stored override by pair
   */
  private record Reading(
      @NotNull Set<LoanerPair> article,
      @Nullable ResolvedLoanerMatrix waiting,
      @NotNull Map<LoanerPair, LoanerPairOverride> overrides) {

    /**
     * Reads the matrix as it stands with the stored overrides.
     *
     * @param state the matrix as it stands
     * @param stored every stored override
     * @return the reading
     */
    static @NotNull Reading of(
        @NotNull LoanerMatrixState state, @NotNull List<LoanerPairOverride> stored) {
      LoanerMatrixState.Pending pending = state.pending();
      return new Reading(
          state.appliedMatrix().pairs(),
          pending == null ? null : pending.matrix(),
          stored.stream().collect(Collectors.toMap(LoanerPairOverride::pair, Function.identity())));
    }

    /**
     * Whether a revision waits that no longer names the pair, even once its open texts are
     * confirmed.
     *
     * @param pair the switched-off granting type and loaner type
     * @return {@code true} when one waits and cannot name it
     */
    boolean waitingDrops(@NotNull LoanerPair pair) {
      return waiting != null && !waiting.mayName(pair);
    }
  }
}
