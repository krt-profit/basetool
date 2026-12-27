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

package de.greluc.krt.profit.basetool.backend.sharing.api;

import java.util.EnumMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How many shares a sharing ban ended.
 *
 * @param byKind the number of every kind, zero included
 */
public record EndedShares(@NotNull @Unmodifiable Map<ShareKind, Integer> byKind) {

  /**
   * Copies the numbers and adds a zero for a kind that is not named.
   *
   * @param byKind the numbers
   */
  public EndedShares {
    Map<ShareKind, Integer> every = new EnumMap<>(ShareKind.class);
    for (ShareKind kind : ShareKind.values()) {
      every.put(kind, byKind.getOrDefault(kind, 0));
    }
    byKind = Map.copyOf(every);
  }

  /**
   * Returns the number of one kind.
   *
   * @param kind the kind
   * @return how many of its shares ended
   */
  public int of(@NotNull ShareKind kind) {
    return byKind.getOrDefault(kind, 0);
  }
}
