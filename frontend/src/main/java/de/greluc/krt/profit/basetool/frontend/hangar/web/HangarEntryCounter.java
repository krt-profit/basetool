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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipListQuery;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Counts one hangar's entries for the counters around its list (REQ-HANGAR-002, REQ-HANGAR-017,
 * REQ-HANGAR-042, REQ-HANGAR-044): a count under the listed page's own query is that page's total,
 * any other one single-entry page read in parallel.
 */
@Slf4j
@RequiredArgsConstructor
final class HangarEntryCounter {

  /** Runs the single-entry reads in parallel. */
  @NotNull private final ParallelPageLoader parallelPageLoader;

  /** Reads the first entry of the hangar under a query; its total is the count. */
  @NotNull private final Function<ShipListQuery, PageResponse<?>> firstEntry;

  /** The query of the listed page. */
  @NotNull private final ShipListQuery listed;

  /** The listed page's total, completing with {@code null} when the page could not be read. */
  @NotNull private final CompletableFuture<Long> listedTotal;

  /**
   * Counts the entries under a query.
   *
   * @param query the filters of the count
   * @param what what the count is of, for the log
   * @return the count, completing with {@code null} when it could not be read
   */
  @NotNull
  CompletableFuture<Long> count(@NotNull ShipListQuery query, @NotNull String what) {
    if (query.equals(listed)) {
      return listedTotal;
    }
    return parallelPageLoader
        .<Long>loadAsync(() -> totalOf(firstEntry.apply(query)))
        .exceptionally(e -> {
          SectionFallback.rethrowHandOff(e);
          log.warn("Failed to count the {} of a hangar", what, e);
          return null;
        });
  }

  /**
   * Reads only the total of a backend page.
   *
   * @param response the single-entry page, or {@code null} when the backend sent no body
   * @return the page's total, or {@code null} without a body
   */
  private static @Nullable Long totalOf(@Nullable PageResponse<?> response) {
    return response == null ? null : response.totalElements();
  }
}
