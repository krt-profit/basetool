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

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells whether objects that left the game under one name have come back under later GUIDs already
 * (REQ-P4K-116), by when each object was first listed and when it left.
 */
final class StarmapSuccession {

  private StarmapSuccession() {}

  /**
   * Whether every retired object has a successor of its own among the retired ones and the present
   * one: an object first listed when it left or later. A successor answers for one object only.
   *
   * @param retired the objects that left the game or are hidden; a hidden one the game still has,
   *     and one that leaves in the present run, have no successor yet
   * @param own the present object, or {@code null} for none
   * @return {@code true} also without a retired object
   */
  static boolean isSettled(@NotNull List<StarmapObject> retired, @Nullable StarmapObject own) {
    List<Instant> listed =
        Stream.concat(retired.stream(), Stream.ofNullable(own))
            .map(StarmapObject::getCreatedAt)
            .filter(Objects::nonNull)
            .toList();
    return retired.stream()
        .map(StarmapObject::getP4kDeletedAt)
        .allMatch(left -> left != null && leftSince(retired, left) <= since(listed, left));
  }

  /**
   * Counts the objects that left the game at a time or later.
   *
   * @param retired the objects
   * @param time the time
   * @return their number
   */
  private static long leftSince(@NotNull List<StarmapObject> retired, @NotNull Instant time) {
    return since(
        retired.stream().map(StarmapObject::getP4kDeletedAt).filter(Objects::nonNull).toList(),
        time);
  }

  /**
   * Counts the times that are not before another one.
   *
   * @param times the times
   * @param time the other time
   * @return their number
   */
  private static long since(@NotNull List<Instant> times, @NotNull Instant time) {
    return times.stream().filter(at -> !at.isBefore(time)).count();
  }
}
