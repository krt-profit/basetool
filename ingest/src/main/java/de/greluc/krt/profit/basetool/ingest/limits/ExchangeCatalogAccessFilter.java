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

package de.greluc.krt.profit.basetool.ingest.limits;

import de.greluc.krt.profit.basetool.ingest.auth.ExchangeTokenGateFilter;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeAnswerCode;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Measures the admitted catalogue reads (REQ-CATX-014): one access-log line and one count by
 * outcome per read, the body bytes of every {@code 200}, and the daily transfers a request answered
 * {@code 200} counted, a {@code resolve}'s included. It runs right after the registry gate and
 * around the limits, so it sees their refusals. The client comes from the gate's request context;
 * the member appears only as the pseudonym the MDC {@code userId} carries, never as a metric label.
 */
@Slf4j
public class ExchangeCatalogAccessFilter extends OncePerRequestFilter {

  /** What a log field shows when the request has no value for it. */
  static final String ABSENT = "-";

  private final MeterRegistry meterRegistry;

  /**
   * Creates the filter and registers its counters at zero for every catalogue domain and outcome.
   *
   * @param meterRegistry holds the counters
   */
  public ExchangeCatalogAccessFilter(@NotNull MeterRegistry meterRegistry) {
    this.meterRegistry = meterRegistry;
    for (String domain : ExchangeRoutes.CATALOG_DOMAINS) {
      for (ExchangeCatalogOutcome outcome : ExchangeCatalogOutcome.values()) {
        requests(MetricNames.EXCHANGE_CLIENT_NONE, domain, outcome);
      }
      meterRegistry.counter(
          MetricNames.EXCHANGE_CATALOG_TRANSFERS,
          MetricNames.TAG_CLIENT_ID,
          MetricNames.EXCHANGE_CLIENT_NONE,
          MetricNames.TAG_DOMAIN,
          domain);
      meterRegistry.counter(
          MetricNames.EXCHANGE_CATALOG_BYTES,
          MetricNames.TAG_CLIENT_ID,
          MetricNames.EXCHANGE_CLIENT_NONE,
          MetricNames.TAG_DOMAIN,
          domain);
    }
  }

  /**
   * Measures an admitted exchange request: a catalogue read in full, any other request only for the
   * catalogue transfers it counted.
   *
   * @param request the request
   * @param response the response
   * @param filterChain the limits and everything after them
   * @throws ServletException if a later filter fails
   * @throws IOException if writing fails
   */
  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain filterChain)
      throws ServletException, IOException {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      filterChain.doFilter(request, response);
      return;
    }
    Optional<ExchangeRoutes.Route> route =
        ExchangeRoutes.find(request.getMethod(), request.getRequestURI());
    String domain = route.map(ExchangeRoutes.Route::catalogDomain).orElse(null);
    if (domain == null) {
      filterChain.doFilter(request, response);
      countTransfers(context, request, response.getStatus());
      return;
    }
    ByteCountingResponse counting = new ByteCountingResponse(response);
    boolean completed = false;
    try {
      filterChain.doFilter(request, counting);
      completed = true;
    } finally {
      measure(context, route.get(), domain, request, counting, completed);
    }
  }

  /**
   * Records one catalogue read: its count by outcome, its bytes and transfers when answered {@code
   * 200}, and its access-log line.
   *
   * @param context the admitted request
   * @param route the catalogue route it read
   * @param domain the catalogue domain the route serves
   * @param request the request
   * @param response the counted response
   * @param completed whether the chain returned rather than threw
   */
  private void measure(
      @NotNull ExchangeRequestContext context,
      @NotNull ExchangeRoutes.Route route,
      @NotNull String domain,
      @NotNull HttpServletRequest request,
      @NotNull ByteCountingResponse response,
      boolean completed) {
    int status = response.getStatus();
    long bytes = response.bytes();
    ExchangeCatalogOutcome outcome =
        completed
            ? ExchangeCatalogOutcome.of(status, ExchangeAnswerCode.of(request))
            : ExchangeCatalogOutcome.FAILED;
    requests(context.clientId(), domain, outcome).increment();
    if (outcome == ExchangeCatalogOutcome.OK) {
      meterRegistry
          .counter(
              MetricNames.EXCHANGE_CATALOG_BYTES,
              MetricNames.TAG_CLIENT_ID,
              context.clientId(),
              MetricNames.TAG_DOMAIN,
              domain)
          .increment(bytes);
      countTransfers(context, request, status);
    }
    String path = request.getRequestURI();
    log.info(
        "catalog read domain={} variant={} version={} page={} status={} bytes={}",
        domain,
        ExchangeRoutes.CATALOG_MEMBER_VARIANT,
        orAbsent(route.catalogVersion(path)),
        orAbsent(route.catalogPageNumber(path)),
        status,
        bytes);
  }

  /**
   * Counts the daily catalogue transfers a request counted and kept, once it is answered {@code
   * 200}.
   *
   * @param context the admitted request
   * @param request the request
   * @param status the answer's status
   */
  private void countTransfers(
      @NotNull ExchangeRequestContext context, @NotNull HttpServletRequest request, int status) {
    ExchangeCatalogTransfers.Counted counted = ExchangeCatalogTransfers.counted(request);
    if (counted == null || status != HttpServletResponse.SC_OK) {
      return;
    }
    meterRegistry
        .counter(
            MetricNames.EXCHANGE_CATALOG_TRANSFERS,
            MetricNames.TAG_CLIENT_ID,
            context.clientId(),
            MetricNames.TAG_DOMAIN,
            counted.scope().domain())
        .increment(counted.transfers());
  }

  /**
   * Returns the request counter of a client, domain and outcome.
   *
   * @param clientId the registry client id
   * @param domain the catalogue domain
   * @param outcome the outcome
   * @return the counter
   */
  private @NotNull Counter requests(
      @NotNull String clientId, @NotNull String domain, @NotNull ExchangeCatalogOutcome outcome) {
    return meterRegistry.counter(
        MetricNames.EXCHANGE_CATALOG_REQUESTS,
        MetricNames.TAG_CLIENT_ID,
        clientId,
        MetricNames.TAG_DOMAIN,
        domain,
        MetricNames.TAG_VARIANT,
        ExchangeRoutes.CATALOG_MEMBER_VARIANT,
        MetricNames.TAG_OUTCOME,
        outcome.getLabel());
  }

  /**
   * Returns a log field's value, or {@link #ABSENT}.
   *
   * @param value the value, or {@code null}
   * @return the value or {@link #ABSENT}
   */
  private static @NotNull String orAbsent(@Nullable String value) {
    return value == null ? ABSENT : value;
  }

  /**
   * Measures admitted exchange requests only; the documents and everything outside are left alone.
   *
   * @param request the current request
   * @return {@code true} to bypass the measuring
   */
  @Override
  protected boolean shouldNotFilter(@NotNull HttpServletRequest request) {
    return ExchangeTokenGateFilter.isUngated(request);
  }
}
