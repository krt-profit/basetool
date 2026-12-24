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

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;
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
  public static final P4kRecordCorrections NONE = new P4kRecordCorrections(List.of());

  /** The applied corrections, in the order they were applied. */
  private final List<Step> steps;

  /**
   * Collects the corrections of a record.
   *
   * @param steps the applied corrections, in the order they were applied
   */
  P4kRecordCorrections(@NotNull List<Step> steps) {
    this.steps = List.copyOf(steps);
  }

  /**
   * One applied correction.
   *
   * @param place the place of the corrected value
   * @param cleared whether the corrected value is {@code null}
   * @param entry what it did to the first list on its path, or {@code null} without a list
   */
  record Step(@NotNull String place, boolean cleared, @Nullable Entry entry) {}

  /**
   * What a correction did to the first list on its path.
   *
   * @param list the list's place
   * @param correction the correction of the entry
   */
  record Entry(@NotNull String list, @NotNull P4kEntryCorrection<Object> correction) {}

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
   * Settles a list the catalogue cannot read completely: the stored one with the corrections of its
   * entries, or the catalogue's when a correction replaces the list or what holds it.
   *
   * @param place the list's place
   * @param read the catalogue's corrected list
   * @param stored the stored list
   * @param type the entries' class
   * @param key the key an entry is found by in the other list
   * @param <E> the entry type
   * @return the list to store
   */
  @NotNull
  public <E> List<E> settle(
      @NotNull String place,
      @NotNull List<E> read,
      @NotNull List<E> stored,
      @NotNull Class<E> type,
      @NotNull Function<E, ?> key) {
    return replace(place) ? read : P4kEntryCorrection.over(stored, entries(place, type), key);
  }

  /**
   * Tells whether a correction replaces a list or what holds it.
   *
   * @param place the list's place
   * @return {@code true} when one does
   */
  public boolean replace(@NotNull String place) {
    return steps.stream()
        .anyMatch(step ->
            within(place, step.place())
                && (step.entry() == null || !step.entry().list().equals(place)));
  }

  /**
   * Lists the corrections of a list's entries.
   *
   * @param place the list's place
   * @param type the entries' class
   * @param <E> the entry type
   * @return the corrections in the order they were applied
   */
  @NotNull
  public <E> List<P4kEntryCorrection<E>> entries(@NotNull String place, @NotNull Class<E> type) {
    return steps.stream()
        .map(Step::entry)
        .filter(Objects::nonNull)
        .filter(entry -> entry.list().equals(place))
        .map(entry -> typed(entry.correction(), type))
        .toList();
  }

  @NotNull
  private static <E> P4kEntryCorrection<E> typed(
      @NotNull P4kEntryCorrection<Object> correction, @NotNull Class<E> type) {
    Object after = correction.after();
    UnaryOperator<E> redo = entry -> type.cast(correction.redo().apply(entry));
    return new P4kEntryCorrection<>(
        type.cast(correction.before()), after == null ? null : type.cast(after), redo);
  }

  @NotNull
  private Stream<Step> touching(@NotNull String place) {
    return steps.stream().filter(step -> overlap(step.place(), place));
  }
}
