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

  /** The header and value by which the page's transport marks a background request. */
  private static final String REQUESTED_WITH = "X-Requested-With";

  private static final String BACKGROUND = "XMLHttpRequest";

  private final LiveSyncClock clock;

  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain filterChain)
      throws ServletException, IOException {
    String mark = clock.now().wire();
    request.setAttribute(REQUEST_ATTRIBUTE, mark);
    if (BACKGROUND.equals(request.getHeader(REQUESTED_WITH))) {
      response.setHeader(HEADER, mark);
    }
    filterChain.doFilter(request, response);
  }
}
