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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Seeded choices among a few GUIDs and names per kind, so that rows and records collide.
 *
 * @param random the source of the choices
 */
record P4kRandomDraws(@NotNull Random random) {

  static final List<UUID> MAKERS = guids(1);
  static final List<UUID> ITEMS = guids(2);
  static final List<UUID> SHIPS = guids(3);
  static final List<UUID> GROUPS = guids(4);
  static final List<UUID> TYPES = guids(5);
  static final List<UUID> COMMODITIES = guids(6);
  static final List<UUID> CATEGORIES = guids(7);
  static final List<UUID> BLUEPRINTS = guids(8);

  /** How many GUIDs and how many names each kind has. */
  private static final int POOL = 4;

  @NotNull
  @Unmodifiable
  private static List<UUID> guids(int kind) {
    return IntStream.range(0, POOL)
        .mapToObj(n -> UUID.fromString("0f000000-0000-4000-8000-0000000d" + kind + "0a" + n))
        .toList();
  }

  int below(int bound) {
    return random.nextInt(bound);
  }

  boolean oneIn(int bound) {
    return below(bound) == 0;
  }

  @NotNull
  <T> T of(@NotNull List<T> pool) {
    return pool.get(below(pool.size()));
  }

  /**
   * Draws some of a pool, each once.
   *
   * @param pool the pool
   * @param <T> what it holds
   * @return at least one, in random order
   */
  @NotNull
  <T> List<T> some(@NotNull List<T> pool) {
    List<T> drawn = new ArrayList<>(pool);
    Collections.shuffle(drawn, random);
    return drawn.subList(0, 1 + below(pool.size()));
  }

  @NotNull
  String name(@NotNull String kind) {
    return of(names(kind));
  }

  @NotNull
  String className(@NotNull String kind) {
    return "TEST_" + name(kind).replace(' ', '_');
  }

  /**
   * Lists the names of a kind.
   *
   * @param kind the kind's word
   * @return the names
   */
  @NotNull
  @Unmodifiable
  static List<String> names(@NotNull String kind) {
    return IntStream.range(0, POOL)
        .mapToObj(n -> "Krtrand " + kind + " " + (char) ('A' + n))
        .toList();
  }
}
