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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.web.ListAddress;
import java.util.List;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

/**
 * Request normalisation and model wiring of the paginated catalogue lists on {@code
 * /admin/materials}, {@code /admin/locations} and {@code /ship-data} (REQ-ADMIN-001).
 *
 * @param page the zero-based page index, never negative
 * @param size the page size, one of {@link #PAGE_SIZES}
 * @param query the stripped name search, or {@code null} when none was given
 * @param resultsOnly whether the browser is replacing the displayed list
 */
record CatalogueListPaging(int page, int size, @Nullable String query, boolean resultsOnly) {

  /** The page sizes the list footer offers. */
  static final @Unmodifiable List<Integer> PAGE_SIZES = List.of(25, 50, 100);

  /** The page size used when none or an unsupported one is requested. */
  static final int DEFAULT_PAGE_SIZE = 25;

  /** The {@code fragment} value that asks for the swapped results fragment only. */
  static final String RESULTS_FRAGMENT = "results";

  /**
   * Normalises the raw request parameters: a missing or negative page becomes 0, a size outside
   * {@link #PAGE_SIZES} becomes {@link #DEFAULT_PAGE_SIZE}, a blank query becomes {@code null}.
   *
   * @param page the requested page, may be {@code null}
   * @param size the requested size, may be {@code null}
   * @param query the requested search, may be {@code null}
   * @param fragment the requested fragment, if any
   * @return the normalised paging
   */
  @Contract(pure = true)
  static @NotNull CatalogueListPaging of(
      @Nullable Integer page,
      @Nullable Integer size,
      @Nullable String query,
      @Nullable String fragment) {
    return new CatalogueListPaging(
        page == null || page < 0 ? 0 : page,
        size != null && PAGE_SIZES.contains(size) ? size : DEFAULT_PAGE_SIZE,
        query == null || query.isBlank() ? null : query.strip(),
        RESULTS_FRAGMENT.equalsIgnoreCase(fragment));
  }

  /**
   * Requires a page with a row list before replacing displayed rows.
   *
   * @param response the requested backend page
   * @param <T> the row type
   * @return the page, including a search with no matches
   * @throws ResponseStatusException if the backend omitted the page or its content
   */
  static <T> @NotNull PageResponse<T> requirePage(@Nullable PageResponse<T> response) {
    if (response == null || response.content() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }
    return response;
  }

  /**
   * Builds the encoded base URL the page links extend, keeping the search.
   *
   * @param path the page path
   * @return the path with the search as query parameter when one is set
   */
  @NotNull
  String baseUrl(@NotNull String path) {
    return ListAddress.of(path).with("query", query).toString();
  }

  /**
   * Adds the rows and pagination attributes, allowing an empty fallback on full pages.
   *
   * @param model the page model
   * @param prefix the list's model prefix, e.g. {@code materials}
   * @param response the backend page, or {@code null} for the full-page fallback
   * @param path the page path for the pagination links
   * @return the page used to render the list
   */
  @NotNull
  PageResponse<?> addTo(
      @NotNull Model model,
      @NotNull String prefix,
      @Nullable PageResponse<?> response,
      @NotNull String path) {
    PageResponse<?> displayed = resultsOnly ? requirePage(response) : response;
    if (displayed == null) {
      displayed = new PageResponse<>(List.of(), page, size, 0L, 0, List.of());
    }
    model.addAttribute(prefix, displayed.content());
    model.addAttribute(prefix + "Page", displayed);
    model.addAttribute("query", query);
    model.addAttribute("pageSize", size);
    model.addAttribute("pageSizes", PAGE_SIZES);
    model.addAttribute("paginationBaseUrl", baseUrl(path));
    return displayed;
  }
}
