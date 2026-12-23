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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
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
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Writes the blueprint stat base values of every catalogue item the run matched or created from the
 * item's {@code stats} (REQ-P4K-030, ADR-0342), each with the origin of the datasets it is read
 * from (REQ-P4K-085), a weapon's base values per fire mode and ammunition (ADR-0449) and the item's
 * facts (REQ-P4K-111); runs after the items are reconciled and writes only on an APPLY. A GUID the
 * catalogue repeats is written from its first record.
 *
 * <p>Every run reports the cells of an item's rows the catalogue cannot read (REQ-P4K-003) and what
 * it does with the values the items no longer carry: they go only when the catalogue's items are
 * complete and the mass guard or its override allows it (REQ-P4K-012). A value the item's stats or
 * facts leave unstated stays, as do the fire modes of a weapon whose ammunition the catalogue
 * lacks. A corrected value is stored either way (REQ-P4K-092). A value that stays without the
 * catalogue's confirmation loses its origin.
 */
@Component
@RequiredArgsConstructor
public class P4kItemStatReconciler {

  /** The name of the blueprint stat base values in the report. */
  static final String STATS = "itemStats";

  /** The name of the fire modes in the report. */
  static final String FIRE_MODES = "weaponModes";

  /** The name of the item facts in the report, the vehicle armour's left out. */
  static final String FACTS = "itemFacts";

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

  /** The run's entity manager. */
  private final EntityManager entityManager;

  /**
   * Reports what the catalogue cannot read and what the run removes, then writes the values of
   * every item the run matched or created.
   *
   * @param catalogue the catalogue
   * @param context the run, whose items are reconciled
   */
  public void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    catalogue.items().forEach(item -> reportUnreadable(item, context));
    List<P4kItemStatChange> changes = changes(catalogue, context);
    P4kTableSweep sweep = new P4kTableSweep(P4kKind.ITEM, catalogue.head(), context);
    boolean removesStats =
        sweep.removes(
            STATS,
            P4kKind.ITEM.getCatalogueField(),
            Math.toIntExact(statRepository.countBySource(GameItemStatSource.P4K)),
            changes.stream().mapToInt(change -> change.vanishedStats().size()).sum());
    boolean removesModes =
        sweep.removes(
            FIRE_MODES,
            P4kKind.ITEM.getCatalogueField(),
            Math.toIntExact(weaponModeRepository.count()),
            changes.stream().mapToInt(change -> change.modes().vanished()).sum());
    Set<GameItemFactGroup> removedFacts = removedFactGroups(changes, catalogue.head(), sweep);
    if (!context.isApply()) {
      return;
    }
    for (P4kItemStatChange change : changes) {
      if (!change.stats().values().isEmpty() || !change.storedStats().isEmpty()) {
        statWriter.writeP4k(
            change.row(),
            change.stats().values(),
            change.stats().origins(),
            change.keptStats(removesStats),
            change.storedStats());
      }
      writeFireModes(change, removesModes);
      if (change.facts() != null || !change.storedFacts().isEmpty()) {
        factWriter.write(change.row(), change.facts(), change.storedFacts(), removedFacts);
      }
    }
    Set<UUID> listed =
        changes.stream().map(change -> change.row().getId()).collect(Collectors.toSet());
    Stream.of(GameItemStat.class, GameItemWeaponMode.class, GameItemFactValue.class)
        .map(entity -> new P4kRowAttestations(entityManager, entity, "gameItem.id"))
        .forEach(attestations -> attestations.withdrawUnlisted(listed));
  }

  /**
   * Reads what the catalogue says about each item the run matched or created, beside the item's
   * stored rows.
   *
   * @param catalogue the catalogue
   * @param context the run
   * @return the items in catalogue order
   */
  @NotNull
  private List<P4kItemStatChange> changes(
      @NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    Map<UUID, P4kKeyedRow> rows = context.stampedRows(P4kKind.ITEM);
    List<UUID> ids = itemIds(rows);
    Map<UUID, List<GameItemStat>> storedStats =
        byItem(ids, statRepository::findByGameItemIdIn, stat -> stat.getGameItem().getId());
    Map<UUID, List<GameItemWeaponMode>> storedModes =
        byItem(ids, weaponModeRepository::findByGameItemIdIn, mode -> mode.getGameItem().getId());
    Map<UUID, List<GameItemFactValue>> storedFacts =
        byItem(ids, factRepository::findByGameItemIdIn, fact -> fact.getGameItem().getId());
    List<P4kItemStatChange> changes = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID guid = P4kGuids.parse(item.guid());
      if (guid == null
          || !(rows.get(guid) instanceof GameItem row)
          || row.getId() == null
          || !seen.add(guid)) {
        continue;
      }
      P4kRecordCorrections corrections = context.corrections(P4kKind.ITEM, item.guid());
      List<GameItemWeaponMode> modes = storedModes.getOrDefault(row.getId(), List.of());
      changes.add(
          new P4kItemStatChange(
              row,
              P4kItemStatExtractor.read(item.stats(), corrections),
              P4kFireModeReading.read(item.stats(), corrections, modes),
              item.facts(),
              storedStats.getOrDefault(row.getId(), List.of()),
              modes,
              storedFacts.getOrDefault(row.getId(), List.of())));
    }
    return changes;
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
   * Decides which fact groups lose the facts the catalogue no longer carries: the vehicle armour
   * and the other groups each as one table, the armour only while its own dataset is complete as
   * well.
   *
   * @param changes the run's items
   * @param head the catalogue's head
   * @param sweep decides and reports
   * @return the groups whose missing facts go
   */
  @NotNull
  private Set<GameItemFactGroup> removedFactGroups(
      @NotNull List<P4kItemStatChange> changes,
      @NotNull P4kCatalogueHead head,
      @NotNull P4kTableSweep sweep) {
    EnumSet<GameItemFactGroup> armor = EnumSet.of(GameItemFactGroup.VEHICLE_ARMOR);
    EnumSet<GameItemFactGroup> others = EnumSet.complementOf(armor);
    String items = P4kKind.ITEM.getCatalogueField();
    Set<GameItemFactGroup> removed = EnumSet.noneOf(GameItemFactGroup.class);
    if (sweep.removes(FACTS, items, known(others), vanished(changes, others))) {
      removed.addAll(others);
    }
    String armorKey = head.isComplete(items) ? P4kCatalogue.VEHICLE_ARMOR : items;
    if (sweep.removes(
        P4kCatalogue.VEHICLE_ARMOR, armorKey, known(armor), vanished(changes, armor))) {
      removed.addAll(armor);
    }
    return removed;
  }

  private int known(@NotNull Set<GameItemFactGroup> groups) {
    Set<GameItemFact> facts =
        groups.stream().flatMap(group -> group.facts().stream()).collect(Collectors.toSet());
    return Math.toIntExact(factRepository.countByFactIn(facts));
  }

  private static int vanished(
      @NotNull List<P4kItemStatChange> changes, @NotNull Set<GameItemFactGroup> groups) {
    return changes.stream().mapToInt(change -> change.vanishedFacts(groups)).sum();
  }

  /**
   * Writes a weapon's fire modes, or withdraws the origin of a list that stays as it is stored.
   *
   * @param change the item
   * @param removes whether the run removes the modes the catalogue no longer lists
   */
  private void writeFireModes(@NotNull P4kItemStatChange change, boolean removes) {
    List<P4kItemStats.FireMode> modes = change.modes().modes();
    if (modes != null && change.modes().isWritten(removes)) {
      weaponModeWriter.write(change.row(), modes, change.modes().origin(), change.storedModes());
    } else {
      change.storedModes().forEach(mode -> mode.setP4kValueOrigin(null));
    }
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
