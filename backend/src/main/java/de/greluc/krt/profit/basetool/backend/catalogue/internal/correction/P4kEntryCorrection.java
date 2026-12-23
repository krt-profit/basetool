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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What one correction did to an entry of a list.
 *
 * @param before the entry as the correction found it
 * @param after the corrected entry, {@code null} for a removed one
 * @param redo applies the correction to another state of the entry
 * @param <E> the entry type
 */
public record P4kEntryCorrection<E>(
    @NotNull E before, @Nullable E after, @NotNull UnaryOperator<E> redo) {

  /**
   * Converts the entry; a correction of a converted entry replaces it as a whole.
   *
   * @param conversion the conversion
   * @param <V> the converted type
   * @return the correction of the converted entry
   */
  @NotNull
  public <V> P4kEntryCorrection<V> as(@NotNull Function<E, V> conversion) {
    V converted = after == null ? null : conversion.apply(after);
    return new P4kEntryCorrection<>(
        conversion.apply(before), converted, entry -> converted == null ? entry : converted);
  }

  /**
   * Applies corrections to a stored list: each to the entry with the key of the one it corrected; a
   * corrected entry the list lacks is added.
   *
   * @param stored the stored entries
   * @param corrections the corrections in the order they were applied
   * @param key the key of an entry
   * @param <E> the entry type
   * @return the corrected copy
   */
  @NotNull
  public static <E> List<E> over(
      @NotNull List<E> stored,
      @NotNull List<P4kEntryCorrection<E>> corrections,
      @NotNull Function<E, ?> key) {
    List<E> corrected = new ArrayList<>(stored);
    for (P4kEntryCorrection<E> correction : corrections) {
      int at = position(corrected, key, key.apply(correction.before()));
      E after = correction.after();
      if (after == null) {
        if (at >= 0) {
          corrected.remove(at);
        }
      } else if (at < 0) {
        corrected.add(after);
      } else {
        corrected.set(at, correction.redo().apply(corrected.get(at)));
      }
    }
    return corrected;
  }

  private static <E> int position(
      @NotNull List<E> entries, @NotNull Function<E, ?> key, @Nullable Object wanted) {
    for (int at = 0; at < entries.size(); at++) {
      if (Objects.equals(key.apply(entries.get(at)), wanted)) {
        return at;
      }
    }
    return -1;
  }
}
