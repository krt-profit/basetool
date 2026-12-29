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

package de.greluc.krt.profit.basetool.frontend.kernel.livesync;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.RequestHeaders.isAjax;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Takes the {@link LiveSyncMark} of a request before anything reads data for it (REQ-FE-015). The
 * head fragment renders it into the page as {@code ${liveSyncMark}}; a background answer carries it
 * in the {@link #HEADER} header, which {@code krt-live-sync-marks.js} reads.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class LiveSyncMarkFilter extends OncePerRequestFilter {

  /** The request attribute the head fragment renders. */
  static final String REQUEST_ATTRIBUTE = "liveSyncMark";

  /** The header of a background answer. */
  static final String HEADER = "X-Live-Sync-Mark";

  private final LiveSyncClock clock;

  /**
   * Captures the mark before the filter chain reads page data and exposes it on AJAX responses.
   *
   * @param request carries the mark for the page template
   * @param response carries the same mark in the header for background calls
   * @param filterChain the remaining filters and servlet
   * @throws ServletException if a downstream filter or servlet fails
   * @throws IOException if the chain cannot read the request or write the response
   */
  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain filterChain)
      throws ServletException, IOException {
    String mark = clock.now().wire();
    request.setAttribute(REQUEST_ATTRIBUTE, mark);
    if (isAjax(request)) {
      response.setHeader(HEADER, mark);
    }
    filterChain.doFilter(request, response);
  }
}
