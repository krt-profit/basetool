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

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;

/**
 * Passes JSON through and notices the escape of the character zero, the one character PostgreSQL
 * stores in no text (REQ-P4K-001). JSON allows a backslash inside a string only, where it always
 * starts an escape, so the bytes tell without a parser.
 */
final class P4kUnstorableTextScan extends FilterInputStream {

  /** The escape of the character zero. */
  private static final byte[] ESCAPE = "\\u0000".getBytes(StandardCharsets.US_ASCII);

  /** How many bytes of the escape the bytes read last match. */
  private int matched;

  private boolean found;

  /**
   * Creates the scan.
   *
   * @param in the JSON
   */
  P4kUnstorableTextScan(@NotNull InputStream in) {
    super(in);
  }

  /**
   * Whether the bytes read so far hold the character.
   *
   * @return {@code true} once its escape was read
   */
  boolean isFound() {
    return found;
  }

  @Override
  public int read() throws IOException {
    int next = super.read();
    if (next >= 0) {
      scan((byte) next);
    }
    return next;
  }

  @Override
  public int read(byte @NotNull [] target, int offset, int length) throws IOException {
    int count = super.read(target, offset, length);
    int end = offset + count;
    int i = offset;
    while (i < end && !found) {
      if (matched == 0) {
        while (i < end && target[i] != ESCAPE[0]) {
          i++;
        }
      }
      if (i < end) {
        scan(target[i++]);
      }
    }
    return count;
  }

  private void scan(byte next) {
    if (next == ESCAPE[matched]) {
      matched++;
      if (matched == ESCAPE.length) {
        found = true;
        matched = 0;
      }
    } else {
      // The byte after a backslash belongs to its escape, a second backslash included.
      matched = next == ESCAPE[0] && matched != 1 ? 1 : 0;
    }
  }
}
