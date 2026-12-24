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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRecordLists.RecordList;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRecordLists.StoredEntries;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Lays the corrections of one record over the lists a run keeps as stored (REQ-P4K-092): a
 * correction changes a value of the one stored entry whose key it identifies without doubt, and
 * nothing else.
 */
@RequiredArgsConstructor
final class P4kKeptEntries {

  /** The record as the catalogue lists it. */
  private final Record raw;

  /** The record's kept lists. */
  private final List<RecordList> lists;

  /** The corrected entries of the lists a correction changed, by place. */
  private final Map<String, StoredEntries> corrected = new HashMap<>();

  /**
   * Tells whether a correction touches a kept list.
   *
   * @param path the correction's path
   * @return {@code true} when it leads to one, into one or around one
   */
  boolean reachedBy(@NotNull P4kCorrectionPath path) {
    return listOn(path) != null;
  }

  /**
   * Applies a correction that touches a kept list.
   *
   * @param path the correction's path
   * @param index its list index, or {@code null}
   * @param value the corrected value, of the path's type
   * @return {@code true} when it touches no kept list, changed a stored entry, or no stored entry
   *     has the key, which {@link #holds} judges; {@code false} when it does not reach a value of
   *     one entry, the key is not unique in the catalogue's or the stored list, or the entry cannot
   *     hold the value or would change its key
   */
  boolean correct(
      @NotNull P4kCorrectionPath path, @Nullable Integer index, @Nullable Object value) {
    RecordList list = listOn(path);
    if (list == null) {
      return true;
    }
    P4kRecordPaths.InEntry reached = P4kRecordPaths.inEntry(raw, path, list.place());
    StoredEntries stored = entries(list);
    if (reached == null || index != null || stored == null) {
      return false;
    }
    Object key = list.key(reached.entry());
    if (positions(list, reached.list(), key).size() != 1) {
      return false;
    }
    List<Integer> found = positions(list, stored.entries(), key);
    if (found.isEmpty()) {
      return true;
    }
    if (found.size() > 1) {
      return false;
    }
    Record changed = changed(stored.entries().get(found.getFirst()), reached.rest(), value);
    if (changed == null || !key.equals(list.key(changed))) {
      return false;
    }
    List<Record> entries = new ArrayList<>(stored.entries());
    entries.set(found.getFirst(), changed);
    corrected.put(list.place(), new StoredEntries(stored.rowId(), entries));
    return true;
  }

  /**
   * Tells whether the stored list agrees with an applied correction: it holds the entry the
   * correction changed, or holds none because the corrected entry stores no row.
   *
   * @param path the correction's path
   * @param record the record with every correction
   * @return {@code false} when a stored entry is missing; {@code true} for a path that touches no
   *     kept list
   */
  boolean holds(@NotNull P4kCorrectionPath path, @NotNull Record record) {
    RecordList list = listOn(path);
    if (list == null) {
      return true;
    }
    P4kRecordPaths.InEntry reached = P4kRecordPaths.inEntry(record, path, list.place());
    StoredEntries stored = entries(list);
    return reached != null
        && stored != null
        && (!list.stores(reached.entry())
            || positions(list, stored.entries(), list.key(reached.entry())).size() == 1);
  }

  /**
   * Returns the changed lists.
   *
   * @return the entries of each list a correction changed, by place
   */
  @NotNull
  @Unmodifiable
  Map<String, StoredEntries> corrected() {
    return Map.copyOf(corrected);
  }

  @Nullable
  private StoredEntries entries(@NotNull RecordList list) {
    StoredEntries changed = corrected.get(list.place());
    return changed == null ? list.stored() : changed;
  }

  /**
   * Replaces a value of an entry.
   *
   * @param entry the entry
   * @param path the value's path in the entry
   * @param value the value
   * @return the entry with the value, or {@code null} when the path reaches nothing in it or it
   *     cannot hold the value
   */
  @Nullable
  private static Record changed(
      @NotNull Record entry, @NotNull P4kCorrectionPath path, @Nullable Object value) {
    if (P4kRecordPaths.read(entry, path, null) == null) {
      return null;
    }
    try {
      return P4kRecordPaths.replace(entry, path, null, value);
    } catch (IllegalArgumentException _) {
      return null;
    }
  }

  @Nullable
  private RecordList listOn(@NotNull P4kCorrectionPath path) {
    return lists.stream()
        .filter(list -> P4kRecordCorrections.overlap(list.place(), path.place()))
        .findFirst()
        .orElse(null);
  }

  @NotNull
  private static List<Integer> positions(
      @NotNull RecordList list, @NotNull List<Record> entries, @NotNull Object key) {
    return IntStream.range(0, entries.size())
        .filter(position -> key.equals(list.key(entries.get(position))))
        .boxed()
        .toList();
  }
}
