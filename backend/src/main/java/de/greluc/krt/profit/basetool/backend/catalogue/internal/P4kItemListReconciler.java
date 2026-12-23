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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps a table of a list of rows per catalogue item in step with the catalogue's items. Every run,
 * a preview included, reports the values the import cannot read and what it does with the rows the
 * catalogue no longer lists. An APPLY writes only while the catalogue states the lists of every
 * item: it replaces the list of each listed item that changed, keeps the one it cannot read but for
 * what a correction changes, and a complete item kind also removes the lists of items it no longer
 * lists. Removing more rows than the mass guard allows needs the admin's override (REQ-P4K-012);
 * without it those rows stay beside the changed ones. A row kept without the catalogue's
 * confirmation loses its origin (REQ-P4K-085).
 *
 * @param <R> the values of a row with their origin, compared by all of them
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
abstract class P4kItemListReconciler<R> {

  /** The run's entity manager. */
  private final EntityManager entityManager;

  /** The completeness key of the lists, which names the table in the report. */
  private final String dataset;

  /**
   * What the catalogue says about an item's list.
   *
   * @param rows the rows the item should hold
   * @param confirmed whether the catalogue states them, rather than the store and a correction
   * @param corrected whether a correction reached the list, so a row it lacks goes in any case
   * @param <R> the row type
   */
  record Listing<R>(@NotNull List<R> rows, boolean confirmed, boolean corrected) {}

  /**
   * What a run changes in the list of one item.
   *
   * @param itemId the item
   * @param stored the stored rows
   * @param wanted the rows the item should hold
   * @param vanished the stored rows the catalogue no longer lists
   * @param <R> the row type
   */
  private record Change<R>(
      @NotNull UUID itemId,
      @NotNull List<R> stored,
      @NotNull List<R> wanted,
      @NotNull List<R> vanished) {}

  /**
   * Reconciles the lists of a run; items must be reconciled first.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  final void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    catalogue.items().forEach(item -> report(item, context));
    Map<UUID, List<R>> stored = storedRows();
    List<Change<R>> changes = changes(catalogue, stored, context);
    boolean removes =
        new P4kTableSweep(P4kKind.ITEM, catalogue.head(), context)
            .removes(
                dataset,
                dataset,
                stored.values().stream().mapToInt(List::size).sum(),
                changes.stream().mapToInt(change -> change.vanished().size()).sum());
    if (context.isApply()) {
      write(changes, catalogue.head().isComplete(dataset), removes);
    }
  }

  /**
   * Compares the stored lists with the catalogue's.
   *
   * @param catalogue the catalogue
   * @param stored the stored rows by item
   * @param context the run
   * @return one change per listed item and per item with rows the catalogue does not list
   */
  @NotNull
  private List<Change<R>> changes(
      @NotNull P4kCatalogue catalogue,
      @NotNull Map<UUID, List<R>> stored,
      @NotNull P4kImportContext context) {
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    List<Change<R>> changes = new ArrayList<>();
    Set<UUID> listed = new HashSet<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      if (itemId == null || !listed.add(itemId)) {
        continue;
      }
      List<R> current = stored.getOrDefault(itemId, List.of());
      Listing<R> listing = listing(item, current, context.corrections(P4kKind.ITEM, item.guid()));
      List<R> wanted = listing.confirmed() ? listing.rows() : withoutOrigins(listing.rows());
      List<R> vanished = listing.corrected() ? List.of() : without(current, wanted);
      changes.add(new Change<>(itemId, current, wanted, vanished));
    }
    boolean itemsListed = catalogue.head().isComplete(P4kKind.ITEM) && !catalogue.items().isEmpty();
    stored.forEach((itemId, current) -> {
      if (!listed.contains(itemId)) {
        changes.add(
            itemsListed
                ? new Change<>(itemId, current, List.of(), current)
                : new Change<>(itemId, current, withoutOrigins(current), List.of()));
      }
    });
    return changes;
  }

  /**
   * Writes the changes of an APPLY.
   *
   * @param changes the changes
   * @param complete whether the catalogue states the lists of every item
   * @param removes whether the run removes the rows the catalogue no longer lists
   */
  private void write(@NotNull List<Change<R>> changes, boolean complete, boolean removes) {
    List<UUID> outdated = new ArrayList<>();
    List<Object> fresh = new ArrayList<>();
    for (Change<R> change : changes) {
      List<R> rows = complete ? settled(change, removes) : confirmed(change);
      if (rows.equals(change.stored())) {
        continue;
      }
      if (!change.stored().isEmpty()) {
        outdated.add(change.itemId());
      }
      rows.forEach(row -> fresh.add(entity(change.itemId(), row)));
    }
    P4kLinkDiff.inChunks(outdated, this::deleteByItems);
    P4kRowBatches.persist(entityManager, fresh);
    log.info(
        "P4K {} stored: rows of {} items deleted, {} rows written",
        dataset,
        outdated.size(),
        fresh.size());
  }

  /**
   * Returns the rows an item holds after the run.
   *
   * @param change the item's change
   * @param removes whether the rows the catalogue no longer lists go
   * @return the rows in their order
   */
  @NotNull
  private List<R> settled(@NotNull Change<R> change, boolean removes) {
    return removes || change.vanished().isEmpty()
        ? change.wanted()
        : ordered(
            Stream.concat(change.wanted().stream(), withoutOrigins(change.vanished()).stream())
                .toList());
  }

  /**
   * Returns the stored rows of an item, only those the catalogue states alike with their origin.
   *
   * @param change the item's change
   * @return the stored rows
   */
  @NotNull
  private List<R> confirmed(@NotNull Change<R> change) {
    return change.stored().stream()
        .map(row -> change.wanted().contains(row) ? row : unattested(row))
        .toList();
  }

  /**
   * Returns the rows whose key another list lacks.
   *
   * @param rows the rows
   * @param others the other list
   * @return the rows only the first list has
   */
  @NotNull
  private List<R> without(@NotNull List<R> rows, @NotNull List<R> others) {
    Set<Object> keys = others.stream().map(this::key).collect(Collectors.toSet());
    return rows.stream().filter(row -> !keys.contains(key(row))).toList();
  }

  @NotNull
  private List<R> withoutOrigins(@NotNull List<R> rows) {
    return rows.stream().map(this::unattested).toList();
  }

  /**
   * Reports what an item states that the import does not know or cannot read.
   *
   * @param item the catalogue item
   * @param context the run
   */
  abstract void report(@NotNull P4kItemDto item, @NotNull P4kImportContext context);

  /**
   * Reads an item's list. One the import cannot read is the stored list, corrected where a
   * correction reaches it.
   *
   * @param item the corrected catalogue item
   * @param stored the stored rows
   * @param corrections the corrections the run laid over the item
   * @return the rows in their order
   */
  @NotNull
  abstract Listing<R> listing(
      @NotNull P4kItemDto item, @NotNull List<R> stored, @NotNull P4kRecordCorrections corrections);

  /**
   * Reads the stored rows.
   *
   * @return the rows in their order, by item
   */
  @NotNull
  abstract Map<UUID, List<R>> storedRows();

  /**
   * Sorts the rows of an item.
   *
   * @param rows the rows
   * @return the rows in their order
   */
  @NotNull
  abstract List<R> ordered(@NotNull List<R> rows);

  /**
   * Returns what tells the rows of an item apart.
   *
   * @param row the row
   * @return its key
   */
  @NotNull
  abstract Object key(@NotNull R row);

  /**
   * Returns a row without its origin.
   *
   * @param row the row
   * @return the row's values, unattested
   */
  @NotNull
  abstract R unattested(@NotNull R row);

  /**
   * Creates the stored form of a row.
   *
   * @param itemId the item
   * @param row the values
   * @return the entity, not yet persisted
   */
  @NotNull
  abstract Object entity(@NotNull UUID itemId, @NotNull R row);

  /**
   * Deletes every row of some items.
   *
   * @param itemIds the items, never empty
   */
  abstract void deleteByItems(@NotNull List<UUID> itemIds);
}
