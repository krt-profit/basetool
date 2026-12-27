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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRecordLists.StoredEntries;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The corrections a run laid over one record, for a reconciler that keeps the stored value of what
 * the catalogue cannot read: a corrected value is stored there too (REQ-P4K-092). A place names a
 * value by its record components without selectors, e.g. {@code stats.weapon.fireModes}.
 */
public final class P4kRecordCorrections {

  /** The corrections of a record without any. */
  public static final P4kRecordCorrections NONE =
      new P4kRecordCorrections(null, List.of(), Map.of());

  @Nullable private final P4kRecord raw;

  /** The applied corrections, in the order they were applied. */
  private final List<Step> steps;

  /** The corrected entries of the lists the run keeps as stored, by place. */
  private final Map<String, StoredEntries> kept;

  /**
   * Collects the corrections of a record.
   *
   * @param raw the record as the catalogue lists it
   * @param steps the applied corrections, in the order they were applied
   * @param kept the stored entries of each list the run keeps and a correction changed, by place
   */
  P4kRecordCorrections(
      @Nullable P4kRecord raw,
      @NotNull List<Step> steps,
      @NotNull Map<String, StoredEntries> kept) {
    this.raw = raw;
    this.steps = List.copyOf(steps);
    this.kept = Map.copyOf(kept);
  }

  /**
   * One applied correction.
   *
   * @param place the place of the corrected value
   * @param cleared whether the corrected value is {@code null}
   */
  record Step(@NotNull String place, boolean cleared) {}

  /**
   * Tells whether two places overlap: they are the same, or one lies in the other.
   *
   * @param place a place
   * @param other another place
   * @return {@code true} when they overlap
   */
  public static boolean overlap(@NotNull String place, @NotNull String other) {
    return within(place, other) || within(other, place);
  }

  private static boolean within(@NotNull String place, @NotNull String outer) {
    return place.equals(outer) || place.startsWith(outer + P4kCorrectionPath.SEPARATOR);
  }

  /**
   * Returns the record without its corrections.
   *
   * @return the record as the catalogue lists it, {@code null} for one without corrections
   */
  @Nullable
  public P4kRecord raw() {
    return raw;
  }

  /**
   * Returns the entries of a list the run keeps as stored, with their corrections.
   *
   * @param place the list's place
   * @param type the entries' class
   * @param rowId the row the caller writes the list of
   * @param <E> the entry type
   * @return the entries in stored order, or {@code null} when no correction changed one of this row
   */
  @Nullable
  public <E extends Record> List<E> kept(
      @NotNull String place, @NotNull Class<E> type, @NotNull UUID rowId) {
    StoredEntries stored = kept.get(place);
    return stored == null || !stored.rowId().equals(rowId)
        ? null
        : stored.entries().stream().map(type::cast).toList();
  }

  /**
   * Tells whether a correction reaches a place.
   *
   * @param place the place
   * @return {@code true} when one overlaps it
   */
  public boolean reach(@NotNull String place) {
    return touching(place).findAny().isPresent();
  }

  /**
   * Tells whether a correction states that there is no value at a place.
   *
   * @param place the place
   * @return {@code true} when one that overlaps it corrects to {@code null}
   */
  public boolean clear(@NotNull String place) {
    return touching(place).anyMatch(Step::cleared);
  }

  /**
   * Tells whether a correction replaces a value or what holds it.
   *
   * @param place the value's place, which leads through no list
   * @return {@code true} when one does
   */
  public boolean replace(@NotNull String place) {
    return steps.stream().anyMatch(step -> within(place, step.place()));
  }

  @NotNull
  private Stream<Step> touching(@NotNull String place) {
    return steps.stream().filter(step -> overlap(step.place(), place));
  }
}
