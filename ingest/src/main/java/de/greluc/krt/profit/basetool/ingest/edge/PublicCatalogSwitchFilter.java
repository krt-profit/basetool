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

package de.greluc.krt.profit.basetool.ingest.edge;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.config.LoggingProperties;
import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogOutcome;
import de.greluc.krt.profit.basetool.ingest.problem.ProblemResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * The gate of the public catalogue surface (REQ-CATX-016): while the switch is off, and for every
 * path or method below {@link PublicCatalogRoutes#SURFACE} no public route answers, it answers
 * {@code 404 NOT_FOUND} with {@code Cache-Control: no-store} before anything is relayed.
 */
@RequiredArgsConstructor
public class PublicCatalogSwitchFilter extends OncePerRequestFilter {

  /** The {@code Cache-Control} of every answer the public surface must not be cached with. */
  public static final String NO_STORE = "no-store";

  /** The detail of a refused path. */
  static final String NOT_FOUND_DETAIL = "No such public catalogue route.";

  /** The switch. */
  private final ExchangePublicCatalogProperties properties;

  /** Writes the problem body. */
  private final ObjectMapper objectMapper;

  /** Names the correlation id the problem carries. */
  private final LoggingProperties loggingProperties;

  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain filterChain)
      throws ServletException, IOException {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    if (properties.enabled() && PublicCatalogRoutes.serves(request.getMethod(), path)) {
      filterChain.doFilter(request, response);
      return;
    }
    (properties.enabled() ? PublicCatalogOutcome.NOT_FOUND : PublicCatalogOutcome.DISABLED)
        .mark(request);
    response.setHeader(HttpHeaders.CACHE_CONTROL, NO_STORE);
    ProblemResponseWriter.write(
        response,
        objectMapper,
        loggingProperties,
        HttpStatus.NOT_FOUND,
        HttpStatus.NOT_FOUND.getReasonPhrase(),
        ExchangeRefusals.NOT_FOUND,
        NOT_FOUND_DETAIL);
  }
}
