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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** How the rows of a snapshot version are packed into pages (REQ-CATX-005). */
class ExchangeCatalogPackerTest {

  @Test
  void noRowsGiveOneEmptyPage() {
    List<List<Integer>> pages = ExchangeCatalogPacker.pack(List.of());

    assertThat(pages).containsExactly(List.of());
  }

  @Test
  void aPageHoldsAtMostOneThousandRows() {
    List<byte[]> rows = IntStream.range(0, 2_001).mapToObj(_ -> new byte[10]).toList();

    List<List<Integer>> pages = ExchangeCatalogPacker.pack(rows);

    assertThat(pages).extracting(List::size).containsExactly(1_000, 1_000, 1);
    assertThat(pages.getFirst().getFirst()).isZero();
    assertThat(pages.getLast().getFirst()).isEqualTo(2_000);
  }

  @Test
  void aPageClosesBeforeARowWouldTakeItsBodyPastOneMebibyte() {
    int rowBytes = 300_000;
    List<byte[]> rows = new ArrayList<>();
    for (int i = 0; i < 7; i++) {
      rows.add(new byte[rowBytes]);
    }

    List<List<Integer>> pages = ExchangeCatalogPacker.pack(rows);

    assertThat(pages).extracting(List::size).containsExactly(3, 3, 1);
    for (List<Integer> page : pages) {
      assertThat(ExchangeCatalogPacker.bodyBound(page.stream().map(rows::get).toList()))
          .isLessThanOrEqualTo(ExchangeCatalogPacker.MAX_PAGE_BYTES);
    }
  }

  @Test
  void aSingleRowTooLargeForAnyPageFailsTheBuild() {
    List<byte[]> rows = List.of(new byte[10], new byte[ExchangeCatalogPacker.MAX_PAGE_BYTES]);

    assertThatThrownBy(() -> ExchangeCatalogPacker.pack(rows))
        .isInstanceOf(ExchangeCatalogBuildException.class)
        .hasMessageContaining("row 1");
  }
}
