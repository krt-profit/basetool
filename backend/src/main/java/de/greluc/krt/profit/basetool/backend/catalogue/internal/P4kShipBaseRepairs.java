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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPaintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Validates the ship-base corrections a complete archive can carry out against current identities:
 * the ones an admin queued (REQ-P4K-049) and the moves the catalogue decides itself (REQ-P4K-051).
 */
@Component
@RequiredArgsConstructor
class P4kShipBaseRepairs {

  private final P4kReviewCaseRepository cases;
  private final P4kShipBaseData baseData;
  private final EntityManager entityManager;

  /**
   * Selects the queued repairs and the catalogue's own moves whose source record, variant and
   * dependent archive data can be refreshed; a ship type an admin queued is not moved otherwise.
   *
   * @param catalogue the incoming catalogue
   * @param loadouts the repeatable stream of its loadouts
   * @param ships the current stored ship types
   * @param aliases the current UEX class aliases and their ship rows
   * @param retiring the ship types this run retires, which hold no identity a repair must respect
   * @param context the run after item and manufacturer reconciliation
   * @return the repairs eligible in this run
   */
  @NotNull
  List<Repair> eligible(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kLoadoutReconciler.LoadoutStream loadouts,
      @NotNull List<ShipType> ships,
      @NotNull Map<String, List<ShipType>> aliases,
      @NotNull Set<UUID> retiring,
      @NotNull P4kImportContext context) {
    if (!catalogue.head().isComplete(P4kKind.SHIP)
        || !catalogue.head().isComplete(P4kCatalogue.PAINTS)
        || !catalogue.head().isComplete(P4kCatalogue.LOADOUTS)
        || catalogue.paints().isEmpty()) {
      return List.of();
    }
    Map<UUID, ShipType> rows = new HashMap<>();
    ships.forEach(ship -> rows.put(Objects.requireNonNull(ship.getId()), ship));
    Map<UUID, List<P4kShipDto>> byGuid = new HashMap<>();
    for (P4kShipDto record : catalogue.ships()) {
      UUID guid = record.parsedGuid();
      if (guid != null) {
        byGuid.computeIfAbsent(guid, _ -> new ArrayList<>()).add(record);
      }
    }
    Predicate<ShipType> retired = row -> row.isP4kRetired() || retiring.contains(row.getId());
    List<Repair> proposed = new ArrayList<>();
    for (P4kReviewCase selection : cases.findByShipRepairRowIdIsNotNull()) {
      Repair repair = eligibleSelection(selection, rows, byGuid, retired, context);
      if (repair != null) {
        proposed.add(repair);
      }
    }
    Set<UUID> selected =
        proposed.stream()
            .map(repair -> repair.row().getId())
            .collect(Collectors.toUnmodifiableSet());
    for (P4kShipIdentityMoves.Move move :
        P4kShipIdentityMoves.find(byGuid, true, ships, selected)) {
      if (isValidBase(
          move.row(), move.base(), move.baseGuid(), move.variant(), rows, retired, context)) {
        proposed.add(new Repair(null, move.row(), move.base(), move.baseGuid()));
      }
    }
    List<Repair> candidates =
        proposed.stream()
            .filter(
                repair -> ownsProjectedIdentity(repair, catalogue.ships(), ships, aliases, retired))
            .filter(repair ->
                departs(repair, byGuid) || paintsResolve(catalogue, repair.base(), context))
            .toList();
    if (candidates.isEmpty()) {
      return List.of();
    }
    Set<UUID> targets =
        candidates.stream().map(Repair::baseGuid).collect(Collectors.toUnmodifiableSet());
    Map<UUID, Boolean> loadoutProof = new HashMap<>();
    loadouts.forEach(loadout -> recordLoadoutProof(loadout, targets, loadoutProof));
    return candidates.stream()
        .filter(repair -> Boolean.TRUE.equals(loadoutProof.get(repair.baseGuid())))
        .toList();
  }

  /**
   * Verifies an admin's base and variant pair against the current stored row and incoming archive.
   *
   * @param selection the pending choice
   * @param rows the stored ships by local id
   * @param byGuid the incoming ships by P4K GUID
   * @param retired whether a stored ship type is out of the game or retired by this run
   * @param context the run
   * @return the approved base input, or null while proof is missing
   */
  @Nullable
  private Repair eligibleSelection(
      @NotNull P4kReviewCase selection,
      @NotNull Map<UUID, ShipType> rows,
      @NotNull Map<UUID, List<P4kShipDto>> byGuid,
      @NotNull Predicate<ShipType> retired,
      @NotNull P4kImportContext context) {
    UUID baseGuid = selection.getGuid();
    UUID oldGuid = selection.getShipRepairVariantGuid();
    UUID rowId = selection.getShipRepairRowId();
    ShipType row = rowId == null ? null : rows.get(rowId);
    if (row == null
        || oldGuid == null
        || !oldGuid.equals(row.getP4kUuid())
        || !baseGuid.equals(row.getExternalUuid())
        || !sameKey(selection.getShipRepairVariantClass(), row.getClassName())
        || row.isHidden()
        || row.isP4kRetired()
        || !P4kShipReviewActions.wikiLive(row)) {
      return null;
    }
    P4kShipDto base = soleRecord(byGuid.get(baseGuid));
    P4kShipDto variant = soleRecord(byGuid.get(oldGuid));
    if (base == null
        || variant == null
        || !sameKey(selection.getShipRepairBaseClass(), base.className())
        || !sameKey(selection.getShipRepairVariantClass(), variant.className())
        || !baseGuid.equals(P4kGuids.parse(variant.variantOf().value()))
        || !isValidBase(row, base, baseGuid, variant, rows, retired, context)) {
      return null;
    }
    return new Repair(selection, row, base, baseGuid);
  }

  /**
   * Checks the base a ship type moves to: a player ship heading its group, with a known vehicle
   * kind, a class name no other record repeats, and a GUID, class name and name no other live ship
   * type holds, whose base data can replace every stored fact; a stored description that is not the
   * variant's own text stays.
   *
   * @param row the moving ship type
   * @param base the base record
   * @param baseGuid the base record's GUID
   * @param variant the variant the ship type holds, or {@code null} for a departed GUID
   * @param rows the stored ships by local id
   * @param retired whether a stored ship type is out of the game or retired by this run
   * @param context the run
   * @return whether the ship type may move to the base
   */
  private boolean isValidBase(
      @NotNull ShipType row,
      @NotNull P4kShipDto base,
      @NotNull UUID baseGuid,
      @Nullable P4kShipDto variant,
      @NotNull Map<UUID, ShipType> rows,
      @NotNull Predicate<ShipType> retired,
      @NotNull P4kImportContext context) {
    UUID rowId = row.getId();
    return !StringUtils.hasText(base.variantOf().value())
        && StringUtils.hasText(base.nameEn())
        && StringUtils.hasText(base.className())
        && P4kClosedSet.parse(P4kShipPlayability.class, base.playability())
            == P4kShipPlayability.PLAYER
        && P4kShipBaseData.vehicleKind(base) != null
        && !context.isRepeatedClassName(P4kKind.SHIP, base.className())
        && (variant == null || !context.isRepeatedClassName(P4kKind.SHIP, variant.className()))
        && rows.values().stream()
            .noneMatch(other ->
                !Objects.equals(rowId, other.getId())
                    && !retired.test(other)
                    && (baseGuid.equals(other.getP4kUuid())
                        || sameKey(base.className(), other.getClassName())
                        || sameKey(base.nameEn(), other.getName())))
        && baseData.canRefreshBase(row, base, variant, context);
  }

  /**
   * Checks aliases and every other archive record that could claim the proposed display name.
   *
   * @param repair the proposed correction
   * @param records the incoming ship records
   * @param ships the stored ship rows
   * @param aliases the UEX class aliases by normalized name
   * @param retired whether a stored ship type is out of the game or retired by this run
   * @return whether any same-name variants can continue to resolve through the base
   */
  private static boolean ownsProjectedIdentity(
      @NotNull Repair repair,
      @NotNull List<P4kShipDto> records,
      @NotNull List<ShipType> ships,
      @NotNull Map<String, List<ShipType>> aliases,
      @NotNull Predicate<ShipType> retired) {
    P4kShipDto base = repair.base();
    UUID rowId = Objects.requireNonNull(repair.row().getId());
    UUID baseGuid = repair.baseGuid();
    if (hasOtherAlias(base.className(), rowId, aliases)) {
      return false;
    }
    for (P4kShipDto record : records) {
      if (!sameKey(base.nameEn(), record.nameEn())) {
        continue;
      }
      UUID guid = record.parsedGuid();
      if (baseGuid.equals(guid)) {
        continue;
      }
      if (guid == null
          || !baseGuid.equals(P4kGuids.parse(record.variantOf().value()))
          || hasOtherAlias(record.className(), rowId, aliases)
          || ships.stream()
              .anyMatch(other ->
                  !rowId.equals(other.getId())
                      && !retired.test(other)
                      && (guid.equals(other.getP4kUuid())
                          || guid.equals(other.getExternalUuid())
                          || sameKey(record.className(), other.getClassName())))) {
        return false;
      }
    }
    return true;
  }

  /**
   * Checks whether a curated UEX class alias resolves to a different local ship.
   *
   * @param className the incoming archive class
   * @param rowId the confirmed local ship id
   * @param aliases the UEX class aliases by normalized name
   * @return whether another ship claims this alias
   */
  private static boolean hasOtherAlias(
      @Nullable String className,
      @NotNull UUID rowId,
      @NotNull Map<String, List<ShipType>> aliases) {
    String key = P4kMatchKeys.fold(className);
    return key != null
        && aliases.getOrDefault(key, List.of()).stream()
            .anyMatch(other -> !rowId.equals(other.getId()));
  }

  /**
   * Tells whether a repair is the catalogue's own move of a ship type whose GUID left it to the
   * successor (REQ-P4K-051). Such a move needs no resolvable paints: a successor paint whose item
   * the Basetool lacks links nothing, as for any other ship (REQ-P4K-041).
   *
   * @param repair the proposed correction
   * @param byGuid the incoming ships by P4K GUID
   * @return whether no admin queued it and the row's GUID is absent from the catalogue
   */
  private static boolean departs(
      @NotNull Repair repair, @NotNull Map<UUID, List<P4kShipDto>> byGuid) {
    UUID held = repair.row().getP4kUuid();
    return repair.selection() == null && held != null && !byGuid.containsKey(held);
  }

  /**
   * Ensures every paint that may fit the base can resolve the item it links.
   *
   * @param catalogue the incoming paints
   * @param base the verified base
   * @param context the run's item mappings
   * @return whether the base's paint references are available
   */
  private boolean paintsResolve(
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kShipDto base,
      @NotNull P4kImportContext context) {
    UUID baseGuid = base.parsedGuid();
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    return catalogue.paints().stream()
        .filter(paint -> mayFit(paint, baseGuid))
        .allMatch(paint -> items.id(paint.itemGuid()) != null);
  }

  /**
   * Tells whether a paint fits a ship, or does not let one tell.
   *
   * @param paint the paint
   * @param ship the ship's P4K GUID
   * @return {@code true} when its list names the ship or cannot be read
   */
  private static boolean mayFit(@NotNull P4kPaintDto paint, @Nullable UUID ship) {
    List<P4kSourced<String>> guids = paint.shipGuids().value();
    return guids == null
        ? paint.shipGuids().keepsStored()
        : guids.stream()
            .map(P4kSourced::value)
            .map(P4kGuids::parse)
            .anyMatch(guid -> guid != null && guid.equals(ship));
  }

  /**
   * Requires one parsed ship loadout with an explicit port tree per repair; its issues are reported
   * by the loadout reconciler as for every other ship (REQ-P4K-040).
   *
   * @param loadout one streamed record
   * @param targets the bases being considered
   * @param proof records validated bases and rejects duplicate or incomplete records
   */
  private static void recordLoadoutProof(
      @NotNull P4kLoadoutDto loadout,
      @NotNull Set<UUID> targets,
      @NotNull Map<UUID, Boolean> proof) {
    UUID guid = P4kGuids.parse(loadout.entityGuid());
    if (guid != null && targets.contains(guid)) {
      proof.merge(guid, loadout.isShip() && loadout.ports() != null, (_, _) -> false);
    }
  }

  /**
   * Returns the single incoming record of a GUID.
   *
   * @param records the records of the GUID
   * @return the record, or null when absent or duplicated
   */
  @Nullable
  private static P4kShipDto soleRecord(@Nullable List<P4kShipDto> records) {
    return records != null && records.size() == 1 ? records.getFirst() : null;
  }

  /**
   * Compares nonblank catalogue keys using the import matcher folding.
   *
   * @param expected the expected key
   * @param actual the observed key
   * @return whether both identify the same key
   */
  private static boolean sameKey(@Nullable String expected, @Nullable String actual) {
    return StringUtils.hasText(expected)
        && Objects.equals(P4kMatchKeys.fold(expected), P4kMatchKeys.fold(actual));
  }

  /**
   * A repair with the authoritative source record and the existing local ship to retain.
   *
   * @param selection the admin's pending review choice, or {@code null} for a move the catalogue
   *     decides (REQ-P4K-051)
   * @param row the stored row that moves
   * @param base the current archive base record
   * @param baseGuid the base record's GUID
   */
  record Repair(
      @Nullable P4kReviewCase selection,
      @NotNull ShipType row,
      @NotNull P4kShipDto base,
      @NotNull UUID baseGuid) {

    /**
     * Records an admin's repair as applied; a move the catalogue decided has no case to finish.
     *
     * @param now the run time
     */
    void finish(@NotNull Instant now) {
      if (selection != null) {
        selection.finishShipRepair(now);
      }
    }
  }
}
