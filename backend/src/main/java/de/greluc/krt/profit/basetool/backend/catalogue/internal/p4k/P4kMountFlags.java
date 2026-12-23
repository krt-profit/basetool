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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a loadout port's flags say about mounting an item on it (REQ-P4K-040), as p4kx reads them.
 *
 * @param editability {@code editable}, {@code uneditable}, {@code conflicting}, {@code
 *     presentUnmarked} or a value the import does not know; read through {@link P4kClosedSet#parse}
 *     as a {@link P4kPortEditability}
 * @param swapOnly whether the port takes another item only in exchange, or {@code null}
 * @param unknownWords the flags p4kx does not interpret, in stored order
 */
public record P4kMountFlags(
    @Nullable String editability,
    @Nullable Boolean swapOnly,
    @NotNull @Unmodifiable List<String> unknownWords) {

  /**
   * Copies the words.
   *
   * @param editability the editability
   * @param swapOnly whether the port only swaps
   * @param unknownWords the flags p4kx does not interpret
   */
  public P4kMountFlags {
    unknownWords = List.copyOf(unknownWords);
  }
}
