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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Names the lists of a record a run keeps as stored because the catalogue does not state them
 * completely (REQ-P4K-003), so a correction can reach a stored entry (REQ-P4K-092).
 */
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class P4kKeptLists {

  private final List<P4kItemListReconciler<?, ?>> tables;
  private final GameItemRepository itemRepository;

  /** A list of a record the run keeps as stored. */
  public interface KeptList {

    /**
     * Returns the place of the list in its record.
     *
     * @return the record components joined by {@code .}
     */
    @NotNull
    String place();

    /**
     * Reads the entries a correction may change.
     *
     * @return the stored entries in their order; none while the catalogue does not state the lists
     *     of every record, since a row it lacks may belong to this list
     */
    @NotNull
    List<Record> entries();

    /**
     * Returns what tells an entry apart.
     *
     * @param entry an entry of the record's list or of {@link #entries}
     * @return its key, which several entries can share
     */
    @NotNull
    Object key(@NotNull Record entry);
  }

  /**
   * Lists the kept lists of a record.
   *
   * @param record the record as the catalogue lists it
   * @param head the catalogue's head
   * @return the lists
   */
  @NotNull
  @Unmodifiable
  public List<KeptList> of(@NotNull P4kRecord record, @NotNull P4kCatalogueHead head) {
    return record instanceof P4kItemDto item
        ? tables.stream()
            .filter(table -> !table.isComplete(head) || table.rows(item) == null)
            .<KeptList>map(table -> new Stored(table, item, table.isComplete(head)))
            .toList()
        : List.of();
  }

  /** A kept list in its table. */
  @RequiredArgsConstructor
  private final class Stored implements KeptList {

    private final P4kItemListReconciler<?, ?> table;
    private final P4kItemDto item;

    /** Whether the catalogue states the lists of every item. */
    private final boolean complete;

    @Override
    @NotNull
    public String place() {
      return table.place();
    }

    @Override
    @NotNull
    public List<Record> entries() {
      return Optional.ofNullable(item.parsedGuid())
          .filter(_ -> complete)
          .flatMap(itemRepository::findByP4kUuid)
          .map(GameItem::getId)
          .map(table::storedEntries)
          .orElse(List.of());
    }

    @Override
    @NotNull
    public Object key(@NotNull Record entry) {
      return table.keyOf(entry);
    }
  }
}
