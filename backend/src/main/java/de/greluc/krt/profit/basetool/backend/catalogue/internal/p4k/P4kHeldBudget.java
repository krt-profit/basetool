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

import org.jetbrains.annotations.NotNull;
import tools.jackson.core.JsonParser;

/**
 * Counts the bytes of catalogue JSON the held fields of one read span, from the parser's byte
 * offsets, and refuses once they pass the limit (REQ-P4K-002).
 */
public final class P4kHeldBudget {

  /** The most bytes the held fields may span together. */
  private final long limitBytes;

  /** The bytes of the held fields already closed. */
  private long closedBytes;

  /** The byte offset where the open held field starts. */
  private long fieldStart;

  /**
   * Creates an empty budget.
   *
   * @param limitBytes the most bytes the held fields may span together
   */
  public P4kHeldBudget(long limitBytes) {
    this.limitBytes = limitBytes;
  }

  /**
   * Opens a held field at the token the parser stands on, its value's first token.
   *
   * @param parser the parser
   */
  public void open(@NotNull JsonParser parser) {
    fieldStart = parser.currentTokenLocation().getByteOffset();
  }

  /**
   * Checks the closed fields plus the open one up to the parser's position against the limit.
   *
   * @param parser the parser
   * @return the bytes counted so far
   * @throws P4kContentTooLargeException when they pass the limit
   */
  public long charge(@NotNull JsonParser parser) {
    long used = closedBytes + parser.currentLocation().getByteOffset() - fieldStart;
    if (used > limitBytes) {
      throw new P4kContentTooLargeException("The part of the catalogue held in memory", limitBytes);
    }
    return used;
  }

  /**
   * Closes the open field at the parser's position, the end of its value.
   *
   * @param parser the parser
   * @throws P4kContentTooLargeException when the held fields pass the limit
   */
  public void close(@NotNull JsonParser parser) {
    closedBytes = charge(parser);
  }
}
