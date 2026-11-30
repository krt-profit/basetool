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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Names beside each row of the waiting revision's diff box the pair overrides it affects
 * (REQ-HANGAR-033, REQ-HANGAR-038): the overrides whose entry check the revision in force meets and
 * the pending revision would fail. Beside an added row that is each *Grant* whose pair the row
 * names and the revision in force does not; beside a dropped row each *Do not grant* whose pair the
 * row names and the pending revision cannot name, a pair an open text of it may still name
 * excepted.
 */
@Component
@RequiredArgsConstructor
class LoanerDiffRows {

  private static final Comparator<LoanerAffectedOverrideDto> BY_NAMES =
      Comparator.comparing(
              (LoanerAffectedOverrideDto entry) -> entry.shipType().name(),
              String.CASE_INSENSITIVE_ORDER)
          .thenComparing(entry -> entry.loanerType().name(), String.CASE_INSENSITIVE_ORDER);

  private final LoanerPairOverrideRepository overrides;
  private final ShipTypeRepository shipTypes;

  /**
   * Gives each row the pending revision adds or drops the overrides it affects, under the current
   * mappings and overrides.
   *
   * @param applied the revision in force through the current mappings, {@link
   *     ResolvedLoanerMatrix#NONE} before the first
   * @param pending the pending revision with its diff against the revision in force
   * @return the added and the dropped rows in their order, each with the overrides it affects
   */
  @NotNull
  Diff of(@NotNull ResolvedLoanerMatrix applied, LoanerMatrixState.@NotNull Pending pending) {
    Map<LoanerPair, LoanerPairSetting> settings = overrides.active().settings();
    Set<LoanerPair> named = applied.pairs();
    ResolvedLoanerMatrix waiting = pending.matrix();
    Map<LoanerMatrixRowText, Set<LoanerPair>> added =
        affected(
            pending.diff().added(),
            waiting,
            pair -> settings.get(pair) == LoanerPairSetting.GRANT && !named.contains(pair));
    Map<LoanerMatrixRowText, Set<LoanerPair>> dropped =
        affected(
            pending.diff().dropped(),
            applied,
            pair -> settings.get(pair) == LoanerPairSetting.DO_NOT_GRANT && !waiting.mayName(pair));
    Map<UUID, ShipType> byId = shipTypesNamed(added, dropped);
    return new Diff(
        rows(pending.diff().added(), added, byId, LoanerPairSetting.GRANT),
        rows(pending.diff().dropped(), dropped, byId, LoanerPairSetting.DO_NOT_GRANT));
  }

  /**
   * Collects for each distinct row the pairs it names that an override of the asked kind holds.
   *
   * @param rows the rows of one side of the diff
   * @param source the revision that holds those rows
   * @param affects whether a pair the row names carries an affected override
   * @return the affected pairs by row
   */
  private static @NotNull Map<LoanerMatrixRowText, Set<LoanerPair>> affected(
      @NotNull List<LoanerMatrixRowText> rows,
      @NotNull ResolvedLoanerMatrix source,
      @NotNull Predicate<LoanerPair> affects) {
    return rows.stream()
        .distinct()
        .collect(
            Collectors.toMap(
                Function.identity(),
                row ->
                    source.pairsOf(row).stream()
                        .filter(affects)
                        .collect(Collectors.toUnmodifiableSet())));
  }

  /**
   * Reads the ship types the affected overrides name, in one query.
   *
   * @param added the affected pairs of the added rows
   * @param dropped the affected pairs of the dropped rows
   * @return the ship types by id
   */
  private @NotNull Map<UUID, ShipType> shipTypesNamed(
      @NotNull Map<LoanerMatrixRowText, Set<LoanerPair>> added,
      @NotNull Map<LoanerMatrixRowText, Set<LoanerPair>> dropped) {
    Set<UUID> ids = new HashSet<>();
    added.values().forEach(pairs -> pairs.forEach(pair -> collect(pair, ids)));
    dropped.values().forEach(pairs -> pairs.forEach(pair -> collect(pair, ids)));
    if (ids.isEmpty()) {
      return Map.of();
    }
    return shipTypes.findAllById(ids).stream()
        .collect(Collectors.toMap(ShipType::getId, Function.identity()));
  }

  /**
   * Adds both types of a pair to a set of ids.
   *
   * @param pair the pair
   * @param ids the ids collected so far
   */
  private static void collect(@NotNull LoanerPair pair, @NotNull Set<UUID> ids) {
    ids.add(pair.shipTypeId());
    ids.add(pair.loanerTypeId());
  }

  /**
   * Builds one side of the diff box, each row with its affected overrides by name.
   *
   * @param rows the rows of the side in their order
   * @param affected the affected pairs by row
   * @param byId the named ship types by id
   * @param setting the setting every override of this side carries
   * @return the side's rows
   */
  private static @NotNull @Unmodifiable List<LoanerDiffRowDto> rows(
      @NotNull List<LoanerMatrixRowText> rows,
      @NotNull Map<LoanerMatrixRowText, Set<LoanerPair>> affected,
      @NotNull Map<UUID, ShipType> byId,
      @NotNull LoanerPairSetting setting) {
    return rows.stream()
        .map(row ->
            new LoanerDiffRowDto(
                row,
                affected.getOrDefault(row, Set.of()).stream()
                    .map(pair -> override(pair, byId, setting))
                    .sorted(BY_NAMES)
                    .toList()))
        .toList();
  }

  /**
   * Names one affected override.
   *
   * @param pair the overridden pair
   * @param byId the named ship types by id
   * @param setting the override's setting
   * @return the override as the diff box names it
   */
  private static @NotNull LoanerAffectedOverrideDto override(
      @NotNull LoanerPair pair,
      @NotNull Map<UUID, ShipType> byId,
      @NotNull LoanerPairSetting setting) {
    return new LoanerAffectedOverrideDto(
        type(byId, pair.shipTypeId()), type(byId, pair.loanerTypeId()), setting);
  }

  /**
   * Names one type of an override; the override's foreign keys keep both types stored.
   *
   * @param byId the named ship types by id
   * @param id the ship type
   * @return the type as the diff box names it
   * @throws NullPointerException when the type was not read, which the foreign keys rule out
   */
  private static @NotNull LoanerTypeDto type(@NotNull Map<UUID, ShipType> byId, @NotNull UUID id) {
    return LoanerTypeDto.of(
        Objects.requireNonNull(byId.get(id), "an override names a stored ship type"));
  }

  /**
   * The two sides of the waiting revision's diff box.
   *
   * @param added the rows the pending revision adds, each with the *Grant* overrides it covers
   * @param dropped the rows of the revision in force it drops, each with the *Do not grant*
   *     overrides it takes with it
   */
  record Diff(
      @NotNull @Unmodifiable List<LoanerDiffRowDto> added,
      @NotNull @Unmodifiable List<LoanerDiffRowDto> dropped) {

    /**
     * Copies the sides so the diff stays immutable.
     *
     * @param added the added rows
     * @param dropped the dropped rows
     */
    Diff {
      added = List.copyOf(added);
      dropped = List.copyOf(dropped);
    }
  }
}
