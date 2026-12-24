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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps what the catalogue states about the factory parts of player ships that are no item
 * (REQ-P4K-123): one row per part, written while the catalogue lists every loadout, every item and
 * every value. A part that became an item or that no player ship mounts loses its row.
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
          P4kCatalogue.CARGO_GRIDS,
          P4kCatalogue.MISSILES,
          P4kCatalogue.RESOURCE_OUTPUT,
          P4kCatalogue.SIGNATURES,
          P4kCatalogue.FLIGHT_CONTROLLERS,
          P4kCatalogue.UNSTATED_DRAW);

  private final LoadoutFactoryPartRepository repository;
  private final EntityManager entityManager;

  /**
   * Reconciles the rows of a run.
   *
   * @param mounted the parts the loadouts of the player ships mount that are neither an item nor a
   *     vehicle
   * @param catalogue the catalogue
   * @param context the run
   */
  void reconcile(
      @NotNull Set<UUID> mounted,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kImportContext context) {
    P4kImportReport report = context.getReport();
    P4kCatalogueHead head = catalogue.head();
    if (mounted.isEmpty() || !SOURCES.stream().allMatch(head::isComplete)) {
      report.sweepTable(
          P4kCatalogue.FACTORY_PARTS,
          mounted.isEmpty() ? P4kSweepOutcome.SKIPPED_EMPTY : P4kSweepOutcome.SKIPPED_PARTIAL,
          Math.toIntExact(repository.count()),
          0);
      return;
    }
    Map<UUID, LoadoutFactoryPartRow> stored = storedRows();
    List<UUID> removed = stored.keySet().stream().filter(guid -> !mounted.contains(guid)).toList();
    boolean held =
        P4kSweeper.exceedsMassGuard(stored.size(), removed.size())
            && !context.isOverrideMassGuard();
    report.sweepTable(
        P4kCatalogue.FACTORY_PARTS,
        held ? P4kSweepOutcome.SKIPPED_MASS_GUARD : P4kSweepOutcome.SWEPT,
        stored.size(),
        removed.size());
    if (context.isApply()) {
      write(rows(mounted, catalogue), stored, held ? List.of() : removed);
    }
  }

  private @NotNull List<LoadoutFactoryPartRow> rows(
      @NotNull Set<UUID> mounted, @NotNull P4kCatalogue catalogue) {
    Map<UUID, LoadoutFactoryPartRow> rows = HashMap.newHashMap(mounted.size());
    for (P4kItemDto item : catalogue.items()) {
      UUID guid = item.parsedGuid();
      if (guid != null && mounted.contains(guid)) {
        rows.putIfAbsent(guid, P4kFactoryPartFacts.of(guid, item));
      }
    }
    mounted.forEach(guid -> rows.computeIfAbsent(guid, P4kFactoryPartFacts::undefined));
    return List.copyOf(rows.values());
  }

  private void write(
      @NotNull List<LoadoutFactoryPartRow> rows,
      @NotNull Map<UUID, LoadoutFactoryPartRow> stored,
      @NotNull List<UUID> removed) {
    List<LoadoutFactoryPartRow> written =
        rows.stream().filter(row -> !row.equals(stored.get(row.getItemGuid()))).toList();
    List<UUID> deleted = new ArrayList<>(removed);
    written.stream()
        .map(LoadoutFactoryPartRow::getItemGuid)
        .filter(stored::containsKey)
        .forEach(deleted::add);
    P4kLinkDiff.inChunks(deleted, repository::deleteAllByIdInBatch);
    P4kRowBatches.persist(entityManager, written);
    log.info(
        "P4K factory parts stored: {} written, {} deleted, {} mounted",
        written.size(),
        removed.size(),
        rows.size());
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
