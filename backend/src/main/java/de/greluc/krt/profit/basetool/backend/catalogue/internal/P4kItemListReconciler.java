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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps a table of a list of rows per catalogue item in step with the catalogue's items. Every run,
 * a preview included, reports the values the import cannot read and what it does with the rows the
 * catalogue no longer lists.
 *
 * <p>An APPLY writes an item's list as a whole or not at all (REQ-P4K-003): it writes the one whose
 * every row and key it reads, while the catalogue states the lists of every item. Any other list
 * stays, but for the value a correction gives the one stored entry it identifies ({@link
 * P4kRecordLists}). Removing more rows than the mass guard allows needs the admin's override
 * (REQ-P4K-012); without it those rows stay beside the written ones. A row kept without the
 * catalogue's confirmation loses its origin (REQ-P4K-085). {@code E} is the entry as the
 * catalogue's record holds it; {@code R} is the values of a row with their origin, compared by all
 * of them.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
abstract class P4kItemListReconciler<E extends Record, R> {

  /** The run's entity manager. */
  private final EntityManager entityManager;

  /** The table. */
  private final Table<E> table;

  /**
   * What names a table and what its lists depend on.
   *
   * @param name the name in the report
   * @param completeness the completeness key of the lists
   * @param place the place of the list in the catalogue's item, its components joined by {@code .}
   * @param entry the entries' class
   * @param outlivesItem whether the rows of an item a complete catalogue does not list stay; those
   *     of a stamped one then do not count for the mass guard
   * @param <E> the entry type
   */
  record Table<E extends Record>(
      @NotNull String name,
      @NotNull String completeness,
      @NotNull String place,
      @NotNull Class<E> entry,
      boolean outlivesItem) {}

  /**
   * What a run changes in the list of one item.
   *
   * @param itemId the item
   * @param stored the stored rows
   * @param wanted the rows the item should hold
   * @param vanished the stored rows the catalogue no longer lists
   * @param standing how the stored rows count for the mass guard
   * @param <R> the row type
   */
  private record Change<R>(
      @NotNull UUID itemId,
      @NotNull List<R> stored,
      @NotNull List<R> wanted,
      @NotNull List<R> vanished,
      @NotNull Standing standing) {}

  /** How the stored rows of an item count for the mass guard. */
  private enum Standing {

    /** The catalogue tells which of the rows are gone. */
    JUDGED,

    /** The catalogue does not tell about the rows. */
    UNJUDGED,

    /** The rows outlive a stamped item the catalogue does not list, so they do not count. */
    RETIRED
  }

  /**
   * Reconciles the lists of a run; items must be reconciled first.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  final void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    catalogue.items().forEach(item -> report(item, context));
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, List<R>> stored = storedRows();
    P4kTableSweep sweep = new P4kTableSweep(P4kKind.ITEM, catalogue.head(), context);
    P4kSweepOutcome unlistedKept =
        sweep.keepsUnlisted(P4kKind.ITEM.getCatalogueField(), !catalogue.items().isEmpty());
    List<Change<R>> changes =
        changes(catalogue, stored, items, unlistedKept == null && !table.outlivesItem(), context);
    boolean complete = isComplete(catalogue.head());
    int vanished = changes.stream().mapToInt(change -> change.vanished().size()).sum();
    int unjudged = countStored(changes, Standing.UNJUDGED);
    P4kTableSweep.Rows rows =
        new P4kTableSweep.Rows(
            countStored(changes, Standing.JUDGED) + unjudged, vanished, unjudged);
    boolean removes =
        complete
            ? sweep.removesListed(table.name(), unlistedKept, rows)
            : sweep.removes(table.name(), table.completeness(), rows);
    if (context.isApply()) {
      write(changes, complete, removes);
    }
  }

  private int countStored(@NotNull List<Change<R>> changes, @NotNull Standing standing) {
    return changes.stream()
        .filter(change -> change.standing() == standing)
        .mapToInt(change -> change.stored().size())
        .sum();
  }

  /**
   * Compares the stored lists with the catalogue's.
   *
   * @param catalogue the catalogue
   * @param stored the stored rows by item
   * @param items the items by GUID
   * @param unlistedGo whether the rows of an item the catalogue does not list are gone
   * @param context the run
   * @return one change per listed item and per item with rows the catalogue does not list
   */
  @NotNull
  private List<Change<R>> changes(
      @NotNull P4kCatalogue catalogue,
      @NotNull Map<UUID, List<R>> stored,
      @NotNull P4kRowIds items,
      boolean unlistedGo,
      @NotNull P4kImportContext context) {
    List<Change<R>> changes = new ArrayList<>();
    Set<UUID> listed = new HashSet<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      if (itemId != null && listed.add(itemId)) {
        changes.add(change(itemId, item, stored.getOrDefault(itemId, List.of()), context));
      }
    }
    stored.forEach((itemId, current) -> {
      if (!listed.contains(itemId)) {
        changes.add(
            unlistedGo
                ? new Change<>(itemId, current, List.of(), current, Standing.JUDGED)
                : new Change<>(
                    itemId,
                    current,
                    withoutOrigins(current),
                    List.of(),
                    table.outlivesItem() && items.isStillStamped(itemId)
                        ? Standing.RETIRED
                        : Standing.UNJUDGED));
      }
    });
    return changes;
  }

  /**
   * Compares the stored list of an item with the catalogue's.
   *
   * @param itemId the item
   * @param item the corrected catalogue item
   * @param stored the stored rows
   * @param context the run
   * @return the change
   */
  @NotNull
  private Change<R> change(
      @NotNull UUID itemId,
      @NotNull P4kItemDto item,
      @NotNull List<R> stored,
      @NotNull P4kImportContext context) {
    P4kRecordCorrections corrections = context.corrections(P4kKind.ITEM, item.guid());
    List<R> uncorrected = corrections.raw() instanceof P4kItemDto raw ? rows(raw) : rows(item);
    List<R> read = storable(itemId, item, context);
    if (uncorrected == null || read == null) {
      List<E> kept = corrections.kept(table.place(), table.entry(), itemId);
      List<R> rows = kept == null ? withoutOrigins(stored) : unattestedRows(kept);
      return new Change<>(itemId, stored, rows, List.of(), Standing.UNJUDGED);
    }
    return new Change<>(
        itemId, stored, read, vanished(stored, read, removed(uncorrected, read)), Standing.JUDGED);
  }

  /**
   * Reads the list of an item unless the table cannot hold one of its rows, which is reported.
   *
   * @param itemId the item
   * @param item the corrected catalogue item
   * @param context the run
   * @return the rows, or {@code null} for a list the stored one outlives
   */
  @Nullable
  private List<R> storable(
      @NotNull UUID itemId, @NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    List<R> read = rows(item);
    if (read == null
        || read.stream().allMatch(row -> P4kColumnLimits.isStorable(entity(itemId, 0, row)))) {
      return read;
    }
    context.getReport().unreadable(P4kKind.ITEM, item, table.place());
    return null;
  }

  /**
   * Lists the keys of the entries the corrections of an item removed from its list.
   *
   * @param uncorrected the list as the catalogue states it
   * @param read the corrected list
   * @return the key of each entry only the first list has
   */
  @NotNull
  private List<Object> removed(@NotNull List<R> uncorrected, @NotNull List<R> read) {
    List<Object> removed = new ArrayList<>();
    uncorrected.forEach(row -> removed.add(key(entry(row))));
    read.forEach(row -> removed.remove(key(entry(row))));
    return removed;
  }

  /**
   * Lists the stored rows the catalogue no longer lists. A row stored alike is still there; the
   * others are counted per key, so of two entries with one key a single one can vanish.
   *
   * @param stored the stored rows
   * @param read the catalogue's rows
   * @param removed the keys of the entries a correction removed, which do not count
   * @return the vanished rows in stored order
   */
  @NotNull
  private List<R> vanished(
      @NotNull List<R> stored, @NotNull List<R> read, @NotNull List<Object> removed) {
    List<E> open = new ArrayList<>(read.stream().map(this::entry).toList());
    List<R> changed = stored.stream().filter(row -> !open.remove(entry(row))).toList();
    List<Object> keys = new ArrayList<>(removed);
    open.forEach(entry -> keys.add(key(entry)));
    return changed.stream().filter(row -> !keys.remove(key(entry(row)))).toList();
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
      for (int position = 0; position < rows.size(); position++) {
        fresh.add(entity(change.itemId(), position, rows.get(position)));
      }
    }
    P4kLinkDiff.inChunks(outdated, this::deleteByItems);
    P4kRowBatches.persist(entityManager, fresh);
    log.info(
        "P4K {} stored: rows of {} items deleted, {} rows written",
        table.name(),
        outdated.size(),
        fresh.size());
  }

  /**
   * Returns the rows an item holds after the run.
   *
   * @param change the item's change
   * @param removes whether the rows the catalogue no longer lists go
   * @return the rows in their order, a written one before a kept one of the same key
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

  @NotNull
  private List<R> withoutOrigins(@NotNull List<R> rows) {
    return rows.stream().map(this::unattested).toList();
  }

  /**
   * Returns the place of the list in the catalogue's item.
   *
   * @return its components joined by {@code .}
   */
  @NotNull
  final String place() {
    return table.place();
  }

  /**
   * Whether the catalogue states the lists of every item.
   *
   * @param head the catalogue's head
   * @return {@code true} when the lists' completeness key is complete
   */
  final boolean isComplete(@NotNull P4kCatalogueHead head) {
    return head.isComplete(table.completeness());
  }

  /**
   * Reads the stored entries of one item.
   *
   * @param itemId the item
   * @return the entries in their order
   */
  @NotNull
  final List<Record> storedEntries(@NotNull UUID itemId) {
    return storedRows(itemId).stream().<Record>map(this::entry).toList();
  }

  /**
   * Returns what tells an entry of the list apart.
   *
   * @param entry an entry of the catalogue's list or of {@link #storedEntries}
   * @return its key
   */
  @NotNull
  final Object keyOf(@NotNull Record entry) {
    return key(table.entry().cast(entry));
  }

  /**
   * Whether the table keeps a row for an entry.
   *
   * @param entry an entry of the catalogue's list
   * @return {@code false} for an entry that states nothing to store
   */
  final boolean stores(@NotNull Record entry) {
    return isStored(table.entry().cast(entry));
  }

  /**
   * Counts what keeps the table from storing a list: the constraints its entries break and the
   * entries that exclude each other.
   *
   * @param entries the entries
   * @param validator checks an entry against the constraints of its class
   * @return the number of findings, {@code 0} for a list the table can store
   */
  final int refusals(@NotNull List<Record> entries, @NotNull Validator validator) {
    int broken = entries.stream().mapToInt(entry -> validator.validate(entry).size()).sum();
    return broken + conflicts(entries.stream().map(table.entry()::cast).toList());
  }

  /**
   * Whether an entry has a row of its own.
   *
   * @param entry the entry
   * @return {@code true} unless the table leaves such an entry out
   */
  boolean isStored(@NotNull E entry) {
    return true;
  }

  /**
   * Counts the entries of a list the table cannot store beside the others.
   *
   * @param entries the entries
   * @return their number
   */
  int conflicts(@NotNull List<E> entries) {
    return 0;
  }

  /**
   * Reports what an item states that the import does not know or cannot read.
   *
   * @param item the catalogue item
   * @param context the run
   */
  abstract void report(@NotNull P4kItemDto item, @NotNull P4kImportContext context);

  /**
   * Reads the list a catalogue item states.
   *
   * @param item the catalogue item
   * @return the rows in their order, or {@code null} when a row, a key or a value cannot be read
   */
  @Nullable
  abstract List<R> rows(@NotNull P4kItemDto item);

  /**
   * Returns a row as the catalogue states it.
   *
   * @param row the row
   * @return the entry
   */
  @NotNull
  abstract E entry(@NotNull R row);

  /**
   * Returns the rows of a corrected list the catalogue does not confirm.
   *
   * @param entries the entries
   * @return the rows without an origin, in their order
   */
  @NotNull
  abstract List<R> unattestedRows(@NotNull List<E> entries);

  /**
   * Returns what tells the entries of an item apart; the catalogue may repeat a key.
   *
   * @param entry the entry
   * @return its key
   */
  @NotNull
  abstract Object key(@NotNull E entry);

  /**
   * Reads the stored rows.
   *
   * @return the rows in their order, by item
   */
  @NotNull
  abstract Map<UUID, List<R>> storedRows();

  /**
   * Reads the stored rows of one item.
   *
   * @param itemId the item
   * @return the rows in their order
   */
  @NotNull
  abstract List<R> storedRows(@NotNull UUID itemId);

  /**
   * Sorts the rows of an item, those of one key in the given order.
   *
   * @param rows the rows
   * @return the rows in their order
   */
  @NotNull
  abstract List<R> ordered(@NotNull List<R> rows);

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
   * @param position the row's place in the item's list
   * @param row the values
   * @return the entity, not yet persisted
   */
  @NotNull
  abstract Object entity(@NotNull UUID itemId, int position, @NotNull R row);

  /**
   * Deletes every row of some items.
   *
   * @param itemIds the items, never empty
   */
  abstract void deleteByItems(@NotNull List<UUID> itemIds);
}
