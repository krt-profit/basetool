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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kKeptLists.KeptList;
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
  private final List<KeptList> lists;

  /** The corrected entries of the lists a correction changed, by place. */
  private final Map<String, List<Record>> corrected = new HashMap<>();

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
   * @return {@code true} when it changed a stored entry or touches no kept list; {@code false} when
   *     it does not reach a value of one entry, or the entry's key is not in the catalogue's and in
   *     the stored list exactly once
   * @throws IllegalArgumentException when the entry cannot hold the value
   */
  boolean correct(
      @NotNull P4kCorrectionPath path, @Nullable Integer index, @Nullable Object value) {
    KeptList list = listOn(path);
    if (list == null) {
      return true;
    }
    P4kRecordPaths.InEntry reached = P4kRecordPaths.inEntry(raw, path, list.place());
    if (reached == null || index != null) {
      return false;
    }
    Object key = list.key(reached.entry());
    List<Record> stored = corrected.getOrDefault(list.place(), list.entries());
    if (positions(list, reached.list(), key).size() != 1) {
      return false;
    }
    List<Integer> found = positions(list, stored, key);
    if (found.size() != 1) {
      return false;
    }
    Record entry = stored.get(found.getFirst());
    if (P4kRecordPaths.read(entry, reached.rest(), null) == null) {
      return false;
    }
    Record changed = P4kRecordPaths.replace(entry, reached.rest(), null, value);
    if (!key.equals(list.key(changed))) {
      return false;
    }
    List<Record> entries = new ArrayList<>(stored);
    entries.set(found.getFirst(), changed);
    corrected.put(list.place(), entries);
    return true;
  }

  /**
   * Returns the changed lists.
   *
   * @return the entries of each list a correction changed, by place
   */
  @NotNull
  @Unmodifiable
  Map<String, List<Record>> corrected() {
    return Map.copyOf(corrected);
  }

  @Nullable
  private KeptList listOn(@NotNull P4kCorrectionPath path) {
    return lists.stream()
        .filter(list -> P4kRecordCorrections.overlap(list.place(), path.place()))
        .findFirst()
        .orElse(null);
  }

  @NotNull
  private static List<Integer> positions(
      @NotNull KeptList list, @NotNull List<Record> entries, @NotNull Object key) {
    return IntStream.range(0, entries.size())
        .filter(position -> key.equals(list.key(entries.get(position))))
        .boxed()
        .toList();
  }
}
