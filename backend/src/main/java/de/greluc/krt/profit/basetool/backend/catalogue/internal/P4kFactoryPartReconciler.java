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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps what the catalogue states about the parts that player ships, and the items a member can
 * mount on them, bring from the factory and that are no item themselves (REQ-P4K-123): one row per
 * part, written while the catalogue lists every loadout, every item and every value. A part that
 * nothing mounts any more loses its row as far as the mass guard allows, one that became an item in
 * any case, as the item holds its values; a row that is kept without the catalogue confirming it
 * loses its attestation.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kFactoryPartReconciler {

  /** Everything a row rests on; one of them incomplete keeps the stored rows. */
  private static final Set<String> SOURCES =
      Set.of(
          P4kKind.ITEM.getCatalogueField(),
          P4kKind.SHIP.getCatalogueField(),
          P4kCatalogue.LOADOUTS,
          P4kCatalogue.ITEM_LOADOUTS,
          P4kCatalogue.CARGO_GRIDS,
          P4kCatalogue.MISSILES,
          P4kCatalogue.RESOURCE_OUTPUT,
          P4kCatalogue.SIGNATURES,
          P4kCatalogue.FLIGHT_CONTROLLERS,
          P4kCatalogue.UNSTATED_DRAW,
          P4kCatalogue.PILOT_CONTROL);

  private final LoadoutFactoryPartRepository repository;
  private final EntityManager entityManager;

  /**
   * Reconciles the rows of a run.
   *
   * @param mounted the parts of {@link P4kMountedParts}
   * @param allMounted whether the catalogue tells every such part; without it one may be missing
   *     from the set, and the stored rows stay
   * @param items the items by P4K GUID
   * @param catalogue the catalogue
   * @param context the run
   */
  void reconcile(
      @NotNull Set<UUID> mounted,
      boolean allMounted,
      @NotNull P4kRowIds items,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kImportContext context) {
    P4kCatalogueHead head = catalogue.head();
    Map<UUID, LoadoutFactoryPartRow> stored = storedRows();
    List<LoadoutFactoryPartRow> changed =
        rows(mounted, catalogue, stored, context).stream()
            .filter(row -> !row.equals(stored.get(row.getItemGuid())))
            .toList();
    List<UUID> becameItems = new ArrayList<>();
    List<UUID> gone = new ArrayList<>();
    for (UUID guid : stored.keySet()) {
      if (!mounted.contains(guid)) {
        (items.id(guid.toString()) == null ? gone : becameItems).add(guid);
      }
    }
    P4kSweepOutcome keeps = keepsRows(mounted, allMounted, head);
    boolean listed = keeps == null;
    boolean removes =
        new P4kTableSweep(P4kKind.ITEM, head, context)
                .removesListed(
                    P4kCatalogue.FACTORY_PARTS,
                    keeps,
                    new P4kTableSweep.Rows(stored.size(), listed ? gone.size() : 0, 0))
            && listed;
    if (!context.isApply()) {
      return;
    }
    List<UUID> replaced =
        changed.stream()
            .map(LoadoutFactoryPartRow::getItemGuid)
            .filter(stored::containsKey)
            .toList();
    List<UUID> kept = new ArrayList<>(removes ? List.of() : gone);
    if (listed) {
      List<UUID> removed = new ArrayList<>(becameItems);
      removed.addAll(removes ? gone : List.of());
      write(changed, replaced, removed);
    } else {
      kept.addAll(becameItems);
      kept.addAll(replaced);
    }
    new P4kRowAttestations(entityManager, LoadoutFactoryPartRow.class, "itemGuid").withdraw(kept);
  }

  /**
   * Tells why a run keeps every stored row.
   *
   * @param mounted the parts of the catalogue's loadouts
   * @param allMounted whether the catalogue tells every part its loadouts mount
   * @param head the catalogue's head
   * @return the reason, or {@code null} when the catalogue states every part
   */
  private static @Nullable P4kSweepOutcome keepsRows(
      @NotNull Set<UUID> mounted, boolean allMounted, @NotNull P4kCatalogueHead head) {
    if (!allMounted) {
      return P4kSweepOutcome.SKIPPED_PARTIAL;
    }
    if (mounted.isEmpty()) {
      return P4kSweepOutcome.SKIPPED_EMPTY;
    }
    return SOURCES.stream().allMatch(head::isComplete) ? null : P4kSweepOutcome.SKIPPED_PARTIAL;
  }

  private @NotNull List<LoadoutFactoryPartRow> rows(
      @NotNull Set<UUID> mounted,
      @NotNull P4kCatalogue catalogue,
      @NotNull Map<UUID, LoadoutFactoryPartRow> stored,
      @NotNull P4kImportContext context) {
    Map<UUID, LoadoutFactoryPartRow> rows = HashMap.newHashMap(mounted.size());
    for (P4kItemDto item : catalogue.items()) {
      UUID guid = item.parsedGuid();
      if (guid != null && mounted.contains(guid)) {
        rows.putIfAbsent(
            guid,
            P4kFactoryPartFacts.of(
                guid, item, stored.get(guid), context.corrections(P4kKind.ITEM, item.guid())));
      }
    }
    mounted.forEach(guid -> rows.computeIfAbsent(guid, P4kFactoryPartFacts::undefined));
    return List.copyOf(rows.values());
  }

  /**
   * Writes the changes of an APPLY.
   *
   * @param written the rows that are new or state something else than the stored ones
   * @param replaced the parts among them that have a row
   * @param removed the parts whose row goes
   */
  private void write(
      @NotNull List<LoadoutFactoryPartRow> written,
      @NotNull List<UUID> replaced,
      @NotNull List<UUID> removed) {
    P4kLinkDiff.inChunks(
        Stream.concat(replaced.stream(), removed.stream()).toList(),
        repository::deleteAllByIdInBatch);
    P4kRowBatches.persist(entityManager, written);
    log.info("P4K factory parts stored: {} written, {} deleted", written.size(), removed.size());
  }

  /**
   * Reads the stored rows, detached, so the run's later flushes do not check them.
   *
   * @return the rows by GUID
   */
  private @NotNull Map<UUID, LoadoutFactoryPartRow> storedRows() {
    Map<UUID, LoadoutFactoryPartRow> stored = new HashMap<>();
    for (LoadoutFactoryPartRow row : repository.findAll()) {
      entityManager.detach(row);
      stored.put(row.getItemGuid(), row);
    }
    return stored;
  }
}
