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

package de.greluc.krt.profit.basetool.backend.kernel;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

/** A page cut from a computed list keeps the list's order and size (REQ-API-005). */
class ListPagesTest {

  private static final List<String> ALL = List.of("a", "b", "c", "d", "e");

  @Test
  void aPage_holdsItsSliceAndTheWholeListsTotal() {
    Page<String> page = ListPages.page(ALL, PageRequest.of(1, 2));

    assertThat(page.getContent()).containsExactly("c", "d");
    assertThat(page.getTotalElements()).isEqualTo(5);
    assertThat(page.getTotalPages()).isEqualTo(3);
  }

  @Test
  void theLastPage_holdsTheRest_andAPagePastTheEndNothing() {
    assertThat(ListPages.page(ALL, PageRequest.of(2, 2)).getContent()).containsExactly("e");
    Page<String> beyond = ListPages.page(ALL, PageRequest.of(7, 2));
    assertThat(beyond.getContent()).isEmpty();
    assertThat(beyond.getTotalElements()).isEqualTo(5);
  }
}
