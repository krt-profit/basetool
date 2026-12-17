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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/** Cuts a page out of a list a service computed in full and ordered itself (REQ-API-005). */
public final class ListPages {

  private ListPages() {}

  /**
   * Returns one page of a list.
   *
   * @param all the whole list, in the order the pages follow
   * @param pageable the page asked for
   * @param <T> the element type
   * @return the page's elements, empty past the end, with the list's size as the total
   */
  @NotNull
  public static <T> Page<T> page(@NotNull List<T> all, @NotNull Pageable pageable) {
    int from = (int) Math.min(pageable.getOffset(), all.size());
    int to = Math.min(from + pageable.getPageSize(), all.size());
    return new PageImpl<>(List.copyOf(all.subList(from, to)), pageable, all.size());
  }
}
