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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How one write of a {@link LoadoutBatch} ended. Only {@link Stored} left something behind.
 *
 * @param <T> what the write answers with
 */
public sealed interface LoadoutAttempt<T> {

  /**
   * The write is part of the caller's transaction.
   *
   * @param answer what the write answered with, or {@code null} for one that answers nothing
   * @param <T> what the write answers with
   */
  record Stored<T>(@Nullable T answer) implements LoadoutAttempt<T> {}

  /**
   * A rule or limit refused the write.
   *
   * @param code the rule
   * @param slots the paths of the slots it refuses, as the request spells them; empty for none
   * @param <T> what the write answers with
   */
  record Refused<T>(@NotNull LoadoutProblemCode code, @NotNull @Unmodifiable List<String> slots)
      implements LoadoutAttempt<T> {

    /**
     * Copies the slots.
     *
     * @param code the rule
     * @param slots the refused slots
     */
    public Refused {
      slots = List.copyOf(slots);
    }
  }

  /**
   * The member has no such ship, loadout, entry or note.
   *
   * @param <T> what the write answers with
   */
  record Missing<T>() implements LoadoutAttempt<T> {}

  /**
   * The part of the loadout changed since the caller saw it.
   *
   * @param <T> what the write answers with
   */
  record Stale<T>() implements LoadoutAttempt<T> {}
}
