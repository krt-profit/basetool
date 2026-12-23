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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Keeps the values in memory, for a backend that runs as a single replica without Redis. */
@RequiredArgsConstructor
class LocalSharedStore implements SharedStore {

  private final Clock clock;
  private final Map<String, Entry> entries = new HashMap<>();

  @NotNull
  @Override
  public synchronized Optional<String> read(@NotNull String key) {
    return Optional.ofNullable(live(key)).map(Entry::text);
  }

  @Override
  public synchronized void write(
      @NotNull String key, @NotNull String value, @NotNull Duration lifetime) {
    entries.values().removeIf(entry -> entry.isOver(clock.instant()));
    entries.put(key, new Entry(value, Set.of(), clock.instant().plus(lifetime)));
  }

  @Override
  public synchronized boolean claim(
      @NotNull String key, @NotNull String value, @NotNull Duration lifetime) {
    if (live(key) != null) {
      return false;
    }
    write(key, value, lifetime);
    return true;
  }

  @NotNull
  @Override
  public synchronized Optional<String> swap(
      @NotNull String key, @NotNull String value, @NotNull Duration lifetime) {
    Optional<String> previous = read(key);
    write(key, value, lifetime);
    return previous;
  }

  @Override
  public synchronized boolean prolong(@NotNull String key, @NotNull Duration lifetime) {
    Entry entry = live(key);
    if (entry == null) {
      return false;
    }
    entries.put(key, entry.withEnd(clock.instant().plus(lifetime)));
    return true;
  }

  @Override
  public synchronized void remove(@NotNull String key) {
    entries.remove(key);
  }

  @Override
  public synchronized void add(
      @NotNull String key, @NotNull String member, @NotNull Duration lifetime) {
    Set<String> members = new HashSet<>(members(key));
    members.add(member);
    entries.put(key, new Entry("", members, clock.instant().plus(lifetime)));
  }

  @Override
  public synchronized void take(@NotNull String key, @NotNull String member) {
    Entry entry = live(key);
    if (entry != null) {
      Set<String> members = new HashSet<>(entry.members());
      members.remove(member);
      entries.put(key, new Entry("", members, entry.end()));
    }
  }

  @NotNull
  @Unmodifiable
  @Override
  public synchronized Set<String> members(@NotNull String key) {
    Entry entry = live(key);
    return entry == null ? Set.of() : entry.members();
  }

  @Override
  public synchronized long count(@NotNull String key, @NotNull Duration lifetime) {
    Entry entry = live(key);
    long count = entry == null ? 1 : Long.parseLong(entry.text()) + 1;
    Instant end = entry == null ? clock.instant().plus(lifetime) : entry.end();
    entries.put(key, new Entry(String.valueOf(count), Set.of(), end));
    return count;
  }

  @Nullable
  private Entry live(@NotNull String key) {
    Entry entry = entries.get(key);
    return entry == null || entry.isOver(clock.instant()) ? null : entry;
  }

  /**
   * A value or a set.
   *
   * @param text the value, empty for a set
   * @param members the members, empty for a value
   * @param end when its lifetime is over
   */
  private record Entry(
      @NotNull String text,
      @NotNull @Unmodifiable Set<String> members,
      @With @NotNull Instant end) {

    private Entry {
      members = Set.copyOf(members);
    }

    private boolean isOver(@NotNull Instant now) {
      return !now.isBefore(end);
    }
  }
}
