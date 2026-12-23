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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Short-lived values every backend replica sees. Each value ends with its lifetime; nothing here
 * outlives a route job for long.
 */
interface SharedStore {

  /**
   * Reads a value.
   *
   * @param key its key
   * @return the value, or nothing once its lifetime is over
   */
  @NotNull
  Optional<String> read(@NotNull String key);

  /**
   * Writes a value over whatever the key holds.
   *
   * @param key its key
   * @param value the value
   * @param lifetime how long it is kept
   */
  void write(@NotNull String key, @NotNull String value, @NotNull Duration lifetime);

  /**
   * Writes a value only when the key holds none.
   *
   * @param key its key
   * @param value the value
   * @param lifetime how long it is kept
   * @return whether the key held none
   */
  boolean claim(@NotNull String key, @NotNull String value, @NotNull Duration lifetime);

  /**
   * Writes a value and returns the one it replaces, in one step.
   *
   * @param key its key
   * @param value the value
   * @param lifetime how long it is kept
   * @return the value the key held, or nothing when it held none
   */
  @NotNull
  Optional<String> swap(@NotNull String key, @NotNull String value, @NotNull Duration lifetime);

  /**
   * Gives a value a new lifetime.
   *
   * @param key its key
   * @param lifetime how long it is kept from now on
   * @return whether the key still held one
   */
  boolean prolong(@NotNull String key, @NotNull Duration lifetime);

  /**
   * Removes a value or a set.
   *
   * @param key its key
   */
  void remove(@NotNull String key);

  /**
   * Adds a member to a set.
   *
   * @param key the set's key
   * @param member the member
   * @param lifetime how long the set is kept from now on
   */
  void add(@NotNull String key, @NotNull String member, @NotNull Duration lifetime);

  /**
   * Takes a member out of a set.
   *
   * @param key the set's key
   * @param member the member
   */
  void take(@NotNull String key, @NotNull String member);

  /**
   * Reads a set.
   *
   * @param key the set's key
   * @return its members, empty once its lifetime is over
   */
  @NotNull
  @Unmodifiable
  Set<String> members(@NotNull String key);

  /**
   * Counts one up.
   *
   * @param key the counter's key
   * @param lifetime how long the counter is kept from its first count on
   * @return the count, one for the first
   */
  long count(@NotNull String key, @NotNull Duration lifetime);
}
