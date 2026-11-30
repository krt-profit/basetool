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

package de.greluc.krt.profit.basetool.testsupport.shard;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One of {@code total} disjoint shards of a test suite, written {@code <index>/<total>} with a
 * 1-based index (REQ-OPS-066).
 *
 * <p>A test class belongs to the shard its fully qualified name selects by {@link String#hashCode},
 * which the Java Language Specification fixes, so every JVM assigns it the same shard, and the
 * shards {@code 1/n} to {@code n/n} together hold every class exactly once.
 *
 * @param index the 1-based position of this shard, at most {@code total}
 * @param total the number of shards the suite is split into, at least 1
 */
public record TestShard(int index, int total) {

  private static final Pattern FORMAT = Pattern.compile("([1-9][0-9]{0,2})/([1-9][0-9]{0,2})");

  /**
   * Validates the position.
   *
   * @throws IllegalArgumentException if {@code total} is below 1 or {@code index} lies outside
   *     {@code 1..total}
   */
  public TestShard {
    if (total < 1 || index < 1 || index > total) {
      throw new IllegalArgumentException(
          "a test shard is <index>/<total> with 1 <= index <= total, got " + index + "/" + total);
    }
  }

  /**
   * Reads a shard written {@code <index>/<total>}, such as {@code 2/3}.
   *
   * @param value the written shard; {@code null} or blank when the whole suite runs
   * @return the shard, or {@code null} when {@code value} is {@code null} or blank
   * @throws IllegalArgumentException if {@code value} is neither blank nor a valid shard
   */
  @Contract("null -> null")
  public static @Nullable TestShard parse(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    Matcher matcher = FORMAT.matcher(value.strip());
    if (!matcher.matches()) {
      throw new IllegalArgumentException(
          "a test shard is written <index>/<total>, such as 1/2, got '" + value + "'");
    }
    return new TestShard(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
  }

  /**
   * Reports whether the test class of the given name belongs to this shard.
   *
   * @param className the fully qualified name of a top-level test class
   * @return {@code true} when this shard runs that class
   */
  public boolean holds(@NotNull String className) {
    return Math.floorMod(className.hashCode(), total) == index - 1;
  }

  /**
   * Writes the shard the way {@link #parse} reads it.
   *
   * @return {@code <index>/<total>}
   */
  @Override
  public @NotNull String toString() {
    return index + "/" + total;
  }
}
