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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPartlyRead;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a correction reaches in its record before the overlay changes it.
 *
 * @param correction the correction
 * @param path its parsed path
 * @param index its list index, or {@code null}
 * @param target the value's type, {@code null} when the correction reaches nothing
 * @param raw the raw value
 * @param value the corrected value
 */
record P4kPlannedCorrection(
    @NotNull P4kCorrection correction,
    @NotNull P4kCorrectionPath path,
    @Nullable Integer index,
    P4kRecordPaths.@Nullable Target target,
    @Nullable Object raw,
    @Nullable Object value) {

  /**
   * Plans a correction that reaches nothing.
   *
   * @param correction the correction
   * @param path its path
   * @param index its list index
   * @return the plan
   */
  @NotNull
  static P4kPlannedCorrection missing(
      @NotNull P4kCorrection correction, @NotNull P4kCorrectionPath path, @Nullable Integer index) {
    return new P4kPlannedCorrection(correction, path, index, null, null, null);
  }

  /**
   * Tells whether the correction removes a list entry: a {@code null} value at a list index.
   *
   * @return {@code true} for a removal
   */
  boolean removal() {
    return target != null && index != null && value == null;
  }

  /**
   * Tells whether the correction removes a list entry the catalogue names but does not give.
   *
   * @return {@code true} for the removal of a missing entry of a {@link P4kPartlyRead} part
   */
  boolean removesUnread() {
    return removal()
        && raw == null
        && P4kPartlyRead.class.isAssignableFrom(Objects.requireNonNull(target).holder());
  }

  /**
   * Tells whether the correction is about an internal game text, which no report shows.
   *
   * @return {@code true} for a game text other than a display name
   */
  boolean gameText() {
    return target != null && target.gameText();
  }

  /**
   * Returns the correction as a reconciler sees it.
   *
   * @return the place of the value and whether the correction clears it
   */
  @NotNull
  P4kRecordCorrections.Step step() {
    return new P4kRecordCorrections.Step(path.place(), value == null);
  }

  /**
   * Applies the correction to its record.
   *
   * @param record the record with the corrections before this one
   * @return the corrected record, or {@code null} when the correction reaches nothing in it or the
   *     record cannot hold the value
   */
  @Nullable
  Record applyTo(@NotNull Record record) {
    if (target == null || P4kRecordPaths.read(record, path, index) == null) {
      return null;
    }
    try {
      return removal()
          ? P4kRecordPaths.remove(record, path, Objects.requireNonNull(index))
          : P4kRecordPaths.replace(record, path, index, value);
    } catch (IllegalArgumentException _) {
      return null;
    }
  }
}
