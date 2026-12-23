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
import tools.jackson.core.JsonToken;

/**
 * The most bytes of catalogue JSON one row of a streamed dataset may span, measured from the
 * parser's byte offsets while the rows are skipped unread (REQ-P4K-002).
 *
 * @param limitBytes the most bytes one row may span
 */
public record P4kStreamedRowLimit(long limitBytes) {

  /**
   * Skips the array the parser stands on and refuses it when one of its rows passes the limit. A
   * row counts from its first byte up to the token after it, so a string row the parser skips
   * without reading its text counts in full; the separator after a row counts with it.
   *
   * @param parser the parser on the array's {@code START_ARRAY}; it ends on the {@code END_ARRAY}
   * @return whether the array holds a row
   * @throws P4kContentTooLargeException when a row passes the limit
   */
  public boolean skipRows(@NotNull JsonParser parser) {
    long rowStart = parser.currentTokenLocation().getByteOffset();
    boolean filled = false;
    while (parser.nextToken() != JsonToken.END_ARRAY) {
      filled = true;
      rowStart = checkedUpTo(parser, rowStart);
      parser.skipChildren();
    }
    checkedUpTo(parser, rowStart);
    return filled;
  }

  /**
   * Checks the bytes from a row's start up to the token the parser stands on.
   *
   * @param parser the parser on the token after the row
   * @param rowStart the byte offset where the row starts
   * @return the byte offset of the token the parser stands on, where the next row starts
   * @throws P4kContentTooLargeException when the row passes the limit
   */
  private long checkedUpTo(@NotNull JsonParser parser, long rowStart) {
    long tokenStart = parser.currentTokenLocation().getByteOffset();
    if (tokenStart - rowStart > limitBytes) {
      throw new P4kContentTooLargeException("A streamed row of the catalogue", limitBytes);
    }
    return tokenStart;
  }
}
