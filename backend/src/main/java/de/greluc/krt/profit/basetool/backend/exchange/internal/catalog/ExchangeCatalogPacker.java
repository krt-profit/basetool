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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Packs the serialised rows of a snapshot version into pages in row order (REQ-CATX-005): a page
 * closes before a row would take its body past {@link #MAX_PAGE_BYTES} or its row count past {@link
 * #MAX_PAGE_ROWS}.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ExchangeCatalogPacker {

  /** The largest page body, 1 MiB. */
  static final int MAX_PAGE_BYTES = 1_048_576;

  /** The most rows a page holds, the {@code maxItems} of {@code catalog-page.schema.json}. */
  static final int MAX_PAGE_ROWS = 1_000;

  /**
   * Bytes held back for the page envelope around the rows array: the domain (at most 32
   * characters), the variant, three numbers of at most 19 digits and the JSON punctuation.
   */
  static final int ENVELOPE_RESERVE = 256;

  /** The brackets of the rows array. */
  private static final int ARRAY_BRACKETS = 2;

  /** The bytes of an empty page body: the envelope reserve and the array's brackets. */
  private static final long EMPTY_PAGE_BYTES = (long) ENVELOPE_RESERVE + ARRAY_BRACKETS;

  /**
   * Splits the rows into pages.
   *
   * @param rows the serialised rows, in row order
   * @return the indexes of each page's rows; a single empty page when there are no rows
   * @throws ExchangeCatalogBuildException when one row alone exceeds a page
   */
  @NotNull
  @Unmodifiable
  static List<List<Integer>> pack(@NotNull List<byte[]> rows) {
    List<List<Integer>> pages = new ArrayList<>();
    List<Integer> page = new ArrayList<>();
    long bytes = EMPTY_PAGE_BYTES;
    for (int i = 0; i < rows.size(); i++) {
      int rowBytes = rows.get(i).length;
      if (EMPTY_PAGE_BYTES + rowBytes > MAX_PAGE_BYTES) {
        throw new ExchangeCatalogBuildException(
            "Catalogue row " + i + " of " + rowBytes + " bytes exceeds a page.");
      }
      long withRow = bytes + rowBytes + (page.isEmpty() ? 0 : 1);
      if (page.size() == MAX_PAGE_ROWS || withRow > MAX_PAGE_BYTES) {
        pages.add(List.copyOf(page));
        page = new ArrayList<>();
        withRow = EMPTY_PAGE_BYTES + rowBytes;
      }
      page.add(i);
      bytes = withRow;
    }
    pages.add(List.copyOf(page));
    return List.copyOf(pages);
  }

  /**
   * Returns the upper bound of a page body holding these rows: the envelope reserve, the array's
   * brackets and the separating commas included.
   *
   * @param rows the page's serialised rows
   * @return the bound in bytes
   */
  static long bodyBound(@NotNull List<byte[]> rows) {
    long bytes = EMPTY_PAGE_BYTES + Math.max(0, rows.size() - 1);
    for (byte[] row : rows) {
      bytes += row.length;
    }
    return bytes;
  }
}
