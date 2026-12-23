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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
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
import org.springframework.stereotype.Component;

/**
 * Writes the blueprint stat base values of every catalogue item the run matched or created from the
 * item's {@code stats} (REQ-P4K-030, ADR-0342), each with the origin of the datasets it is read
 * from (REQ-P4K-085), a weapon's base values per fire mode and ammunition (ADR-0449) and the item's
 * facts (REQ-P4K-111); runs after the items are reconciled and writes only on an APPLY. Every run
 * reports the cells of an item's rows the catalogue cannot read (REQ-P4K-003). A GUID the catalogue
 * repeats is written from its first record. A stored P4K value the item no longer carries is
 * removed only when the catalogue's items are complete and the item's stats or facts do not leave
 * it unstated; a weapon whose ammunition the catalogue lacks keeps its stored fire modes, as does
 * one an incomplete catalogue states fewer modes of. A corrected value is stored either way
 * (REQ-P4K-092).
 */
@Component
@RequiredArgsConstructor
public class P4kItemStatReconciler {

  /** The most item ids one read of the stored values names. */
  static final int READ_CHUNK = 1_000;

  /** Reads the stored values of the run's items. */
  private final GameItemStatRepository statRepository;

  /** Stores the values with the P4K as their source. */
  private final GameItemStatWriter statWriter;

  /** Reads the stored fire modes of the run's items. */
  private final GameItemWeaponModeRepository weaponModeRepository;

  /** Stores the fire modes. */
  private final GameItemWeaponModeWriter weaponModeWriter;

  /** Reads the stored item facts of the run's items. */
  private final GameItemFactValueRepository factRepository;

  /** Stores the item facts. */
  private final GameItemFactWriter factWriter;

  /**
   * Reports what the catalogue cannot read, then writes the values of every item the run matched or
   * created.
   *
   * @param catalogue the catalogue
   * @param context the run, whose items are reconciled
   */
  public void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    catalogue.items().forEach(item -> reportUnreadable(item, context));
    if (!context.isApply()) {
      return;
    }
    boolean removeMissing = catalogue.head().isComplete(P4kKind.ITEM);
    Set<GameItemFactGroup> completeFacts = completeFactGroups(catalogue.head(), removeMissing);
    Map<UUID, P4kKeyedRow> rows = context.stampedRows(P4kKind.ITEM);
    List<UUID> ids = itemIds(rows);
    Map<UUID, List<GameItemStat>> stored =
        byItem(ids, statRepository::findByGameItemIdIn, stat -> stat.getGameItem().getId());
    Map<UUID, List<GameItemWeaponMode>> storedModes =
        byItem(ids, weaponModeRepository::findByGameItemIdIn, mode -> mode.getGameItem().getId());
    Map<UUID, List<GameItemFactValue>> storedFacts =
        byItem(ids, factRepository::findByGameItemIdIn, fact -> fact.getGameItem().getId());
    Set<UUID> written = new HashSet<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID guid = P4kGuids.parse(item.guid());
      if (guid == null || !(rows.get(guid) instanceof GameItem row) || !written.add(guid)) {
        continue;
      }
      P4kItemStats stats = item.stats();
      P4kRecordCorrections corrections = context.corrections(P4kKind.ITEM, item.guid());
      P4kItemStatExtractor.Reading reading = P4kItemStatExtractor.read(stats, corrections);
      List<GameItemStat> current = storedOf(stored, row);
      if (!reading.values().isEmpty() || !current.isEmpty()) {
        statWriter.writeP4k(
            row, reading.values(), reading.origins(), reading.unstated(), current, removeMissing);
      }
      writeFireModes(row, stats, corrections, storedOf(storedModes, row), removeMissing);
      List<GameItemFactValue> currentFacts = storedOf(storedFacts, row);
      if (item.facts() != null || !currentFacts.isEmpty()) {
        factWriter.write(row, item.facts(), currentFacts, completeFacts);
      }
    }
  }

  /**
   * Reports each cell of an item's stat sources the catalogue cannot read.
   *
   * @param item the item
   * @param context the run
   */
  private static void reportUnreadable(
      @NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    if (item.stats() != null) {
      item.stats().unreadable().values().stream()
          .flatMap(Set::stream)
          .sorted()
          .forEach(path -> context.getReport().unreadable(P4kKind.ITEM, item, path));
    }
  }

  /**
   * Names the fact groups whose missing values are facts: every group when the items are complete,
   * the vehicle armour only when its own dataset is complete as well.
   *
   * @param head the catalogue's head
   * @param itemsComplete whether the catalogue's items are complete
   * @return the complete groups
   */
  @NotNull
  static Set<GameItemFactGroup> completeFactGroups(
      @NotNull P4kCatalogueHead head, boolean itemsComplete) {
    Set<GameItemFactGroup> complete = EnumSet.noneOf(GameItemFactGroup.class);
    if (itemsComplete) {
      complete.addAll(EnumSet.allOf(GameItemFactGroup.class));
      if (!head.isComplete(P4kCatalogue.VEHICLE_ARMOR)) {
        complete.remove(GameItemFactGroup.VEHICLE_ARMOR);
      }
    }
    return complete;
  }

  /**
   * Writes a weapon's fire modes with the strictest origin of its stats. Modes the stats leave
   * unstated stay as they are stored but for what a correction changes, which marks the list as
   * encrypted.
   *
   * @param row the item's row
   * @param stats the item's stats, or {@code null} when the catalogue states none
   * @param corrections the corrections the run laid over the item
   * @param current the row's stored fire modes
   * @param removeMissing whether the catalogue's items are complete
   */
  private void writeFireModes(
      @NotNull GameItem row,
      @Nullable P4kItemStats stats,
      @NotNull P4kRecordCorrections corrections,
      @NotNull List<GameItemWeaponMode> current,
      boolean removeMissing) {
    List<P4kItemStats.FireMode> modes = P4kItemStatExtractor.fireModes(stats);
    P4kValueOrigin origin = stats == null ? P4kValueOrigin.ENCRYPTED : stats.origin();
    if (P4kItemStatExtractor.fireModesUnstated(stats)) {
      if (!corrections.reach(P4kItemStatPlaces.FIRE_MODES)) {
        return;
      }
      origin = P4kValueOrigin.ENCRYPTED;
      modes =
          corrections.settle(
              P4kItemStatPlaces.FIRE_MODES,
              modes,
              GameItemWeaponModeWriter.modes(current),
              P4kItemStats.FireMode.class,
              P4kItemStatReconciler::modeKey);
    }
    if (!removeMissing && lacksMode(modes, GameItemWeaponModeWriter.modes(current))) {
      return;
    }
    if (!modes.isEmpty() || !current.isEmpty()) {
      weaponModeWriter.write(row, modes, origin, current, removeMissing);
    }
  }

  /**
   * Whether a list lacks a mode another one has.
   *
   * @param modes the list
   * @param stored the other list
   * @return {@code true} when a mode of a fire mode index and ammunition role is missing
   */
  private static boolean lacksMode(
      @NotNull List<P4kItemStats.FireMode> modes, @NotNull List<P4kItemStats.FireMode> stored) {
    Set<List<Object>> listed =
        modes.stream().map(P4kItemStatReconciler::modeKey).collect(Collectors.toSet());
    return !stored.stream().allMatch(mode -> listed.contains(modeKey(mode)));
  }

  /**
   * Returns what tells the entries of a fire-mode list apart.
   *
   * @param mode the entry
   * @return its fire mode index and ammunition role
   */
  @NotNull
  private static List<Object> modeKey(@NotNull P4kItemStats.FireMode mode) {
    return Arrays.asList(mode.modeIndex(), mode.ammunitionRole());
  }

  /**
   * Returns the stored rows of one item.
   *
   * @param stored the stored rows by item id
   * @param row the item's row
   * @param <T> the row type
   * @return the item's rows, empty for a row without an id
   */
  @NotNull
  private static <T> List<T> storedOf(@NotNull Map<UUID, List<T>> stored, @NotNull GameItem row) {
    return row.getId() == null ? List.of() : stored.getOrDefault(row.getId(), List.of());
  }

  /**
   * Lists the ids of the run's item rows.
   *
   * @param rows the run's item rows by GUID
   * @return the ids of the persisted game items
   */
  @NotNull
  private static List<UUID> itemIds(@NotNull Map<UUID, P4kKeyedRow> rows) {
    return rows.values().stream()
        .filter(GameItem.class::isInstance)
        .map(row -> ((GameItem) row).getId())
        .filter(Objects::nonNull)
        .toList();
  }

  /**
   * Reads the stored rows of the items in chunks of {@value #READ_CHUNK} ids.
   *
   * @param ids the items' ids
   * @param read reads the rows of one chunk of ids
   * @param itemId the id of the item a row belongs to
   * @param <T> the row type
   * @return the stored rows by item id
   */
  @NotNull
  private static <T> Map<UUID, List<T>> byItem(
      @NotNull List<UUID> ids,
      @NotNull Function<List<UUID>, List<T>> read,
      @NotNull Function<T, UUID> itemId) {
    Map<UUID, List<T>> byItem = new HashMap<>();
    for (int from = 0; from < ids.size(); from += READ_CHUNK) {
      List<UUID> chunk = ids.subList(from, Math.min(ids.size(), from + READ_CHUNK));
      for (T stored : read.apply(chunk)) {
        byItem.computeIfAbsent(itemId.apply(stored), _ -> new ArrayList<>()).add(stored);
      }
    }
    return byItem;
  }
}
