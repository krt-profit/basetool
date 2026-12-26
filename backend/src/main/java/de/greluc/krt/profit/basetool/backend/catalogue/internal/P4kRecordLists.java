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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Names the lists of a record the import stores row by row, so a correction can reach an entry of a
 * list the run keeps as stored and is refused when its table cannot hold the corrected list
 * (REQ-P4K-092).
 */
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class P4kRecordLists {

  private final List<P4kItemListReconciler<?, ?>> tables;
  private final GameItemRepository itemRepository;
  private final Validator validator;

  /** A list of a record. */
  public interface RecordList {

    /**
     * Returns the place of the list in its record.
     *
     * @return the record components joined by {@code .}
     */
    @NotNull
    String place();

    /**
     * Tells whether the run keeps the list as stored, because the catalogue does not state it
     * completely (REQ-P4K-003).
     *
     * @return {@code true} for a kept list
     */
    boolean kept();

    /**
     * Reads the entries of a kept list a correction may change.
     *
     * @return the stored entries; {@code null} when no stored item is the record's for sure, or
     *     while the catalogue does not state the lists of every record, since a row it lacks may
     *     belong to this list
     */
    @Nullable
    StoredEntries stored();

    /**
     * Returns what tells an entry apart.
     *
     * @param entry an entry of the record's list or of {@link #stored}
     * @return its key, which several entries can share
     */
    @NotNull
    Object key(@NotNull Record entry);

    /**
     * Tells whether the table keeps a row for an entry.
     *
     * @param entry an entry of the record's list
     * @return {@code false} for an entry that states nothing to store
     */
    boolean stores(@NotNull Record entry);

    /**
     * Counts what keeps the table from storing the list with some entries.
     *
     * @param entries the entries
     * @return the number of findings, {@code 0} when the table can store them
     */
    int refusals(@NotNull List<Record> entries);
  }

  /**
   * The entries of a list as stored.
   *
   * @param rowId the row the list belongs to
   * @param entries the entries in their order
   */
  public record StoredEntries(@NotNull UUID rowId, @NotNull @Unmodifiable List<Record> entries) {

    /** Copies the entries. */
    public StoredEntries {
      entries = List.copyOf(entries);
    }
  }

  /**
   * Binds the lists to the catalogue of a run.
   *
   * @param catalogue the catalogue as the reader parsed it
   * @return the lists of its records
   */
  @NotNull
  public OfCatalogue of(@NotNull P4kCatalogue catalogue) {
    return new OfCatalogue(catalogue);
  }

  /** The lists of the records of one catalogue. */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public final class OfCatalogue {

    private final P4kCatalogue catalogue;

    /** The stored item of each listed record, read when a correction first reaches a kept list. */
    @Nullable private Map<UUID, UUID> rows;

    /**
     * Names the lists of a record.
     *
     * @param record the record as the catalogue lists it
     * @return the lists, empty for a record without any
     */
    @NotNull
    @Unmodifiable
    public List<RecordList> of(@NotNull P4kRecord record) {
      return record instanceof P4kItemDto item
          ? tables.stream()
              .<RecordList>map(
                  table -> new ItemList(this, table, item, table.isComplete(catalogue.head())))
              .toList()
          : List.of();
    }

    /**
     * Finds the stored item a record has after the run matched it (REQ-P4K-055).
     *
     * @param guid the record's GUID, or {@code null}
     * @return the item's id, or {@code null} when none is the record's for sure
     */
    @Nullable
    private UUID row(@Nullable UUID guid) {
      if (rows == null) {
        List<GameItem> stored = itemRepository.findAll();
        rows =
            P4kItemCoverage.of(
                    catalogue.items(), stored, GameItem::getP4kUuid, GameItem::getClassName)
                .rowsByRecord(stored);
      }
      return guid == null ? null : rows.get(guid);
    }
  }

  /** A list of an item in its table. */
  @RequiredArgsConstructor
  private final class ItemList implements RecordList {

    private final OfCatalogue run;
    private final P4kItemListReconciler<?, ?> table;
    private final P4kItemDto item;

    /** Whether the catalogue states the lists of every item. */
    private final boolean complete;

    /** Whether {@link #stored} was read; every correction of the item asks for it anew. */
    private boolean read;

    @Nullable private StoredEntries stored;

    @Override
    @NotNull
    public String place() {
      return table.place();
    }

    @Override
    public boolean kept() {
      return !complete || table.rows(item) == null;
    }

    @Override
    @Nullable
    public StoredEntries stored() {
      if (!read) {
        UUID row = complete ? run.row(item.parsedGuid()) : null;
        stored = row == null ? null : new StoredEntries(row, table.storedEntries(row));
        read = true;
      }
      return stored;
    }

    @Override
    @NotNull
    public Object key(@NotNull Record entry) {
      return table.keyOf(entry);
    }

    @Override
    public boolean stores(@NotNull Record entry) {
      return table.stores(entry);
    }

    @Override
    public int refusals(@NotNull List<Record> entries) {
      return table.refusals(entries, validator);
    }
  }
}
