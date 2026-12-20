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

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.config.LoggingProperties;
import de.greluc.krt.profit.basetool.ingest.edge.ClientNetworks;
import de.greluc.krt.profit.basetool.ingest.edge.PublicCatalogSwitchFilter;
import de.greluc.krt.profit.basetool.ingest.edge.RateLimitBuckets;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.PublicCatalogOutcome;
import de.greluc.krt.profit.basetool.ingest.problem.ProblemResponseWriter;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * The in-memory limits of the public catalogue (REQ-CATX-017): each client network may send {@link
 * ExchangePublicCatalogProperties#perIpPerMinute()} requests a minute, else {@code 429
 * RATE_LIMITED}; the whole route admits {@link ExchangePublicCatalogProperties#globalPerMinute()} a
 * minute, else {@code 503 PUBLIC_CATALOG_BUSY}. A request refused per network takes nothing from
 * the global budget. Every refusal carries {@code Retry-After} and {@code no-store}.
 */
public class PublicCatalogLimitFilter extends OncePerRequestFilter {

  /** The code of a request refused because the route's global budget is spent. */
  public static final String BUSY = "PUBLIC_CATALOG_BUSY";

  /** The {@code Retry-After} of {@link #BUSY}, one refill period. */
  static final long BUSY_RETRY_AFTER_SECONDS = 60;

  /** The refill period of both limits. */
  static final Duration PERIOD = Duration.ofMinutes(1);

  /** The most networks tracked at once, bounding the buckets' memory. */
  static final int MAX_TRACKED_NETWORKS = 50_000;

  /** The detail of a request over its network's limit. */
  static final String RATE_LIMITED_DETAIL =
      "Too many public catalogue requests from this network; retry after Retry-After.";

  /** The detail of a request over the route's global budget. */
  static final String BUSY_DETAIL =
      "The public catalogue admits no more requests this minute; retry after Retry-After.";

  private final Map<String, Bucket> buckets = RateLimitBuckets.boundedLru(MAX_TRACKED_NETWORKS);
  private final Bucket global;
  private final ExchangePublicCatalogProperties properties;
  private final ObjectMapper objectMapper;
  private final LoggingProperties loggingProperties;

  /**
   * Creates the filter with fresh, full buckets.
   *
   * @param properties the limits
   * @param objectMapper writes the problem body
   * @param loggingProperties names the correlation id the problem carries
   */
  public PublicCatalogLimitFilter(
      @NotNull ExchangePublicCatalogProperties properties,
      @NotNull ObjectMapper objectMapper,
      @NotNull LoggingProperties loggingProperties) {
    this.properties = properties;
    this.objectMapper = objectMapper;
    this.loggingProperties = loggingProperties;
    this.global =
        RateLimitBuckets.newBucket(
            properties.globalPerMinute(), properties.globalPerMinute(), PERIOD);
  }

  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain filterChain)
      throws ServletException, IOException {
    Bucket bucket =
        buckets.computeIfAbsent(
            ClientNetworks.of(request.getRemoteAddr()),
            _ ->
                RateLimitBuckets.newBucket(
                    properties.perIpPerMinute(), properties.perIpPerMinute(), PERIOD));
    ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
    if (!probe.isConsumed()) {
      long wait = TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill());
      long retryAfter = Math.max(1, wait);
      refuse(
          request,
          response,
          PublicCatalogOutcome.RATE_LIMITED,
          HttpStatus.TOO_MANY_REQUESTS,
          ExchangeRefusals.RATE_LIMITED,
          RATE_LIMITED_DETAIL,
          retryAfter);
      return;
    }
    if (!global.tryConsume(1)) {
      refuse(
          request,
          response,
          PublicCatalogOutcome.BUSY,
          HttpStatus.SERVICE_UNAVAILABLE,
          BUSY,
          BUSY_DETAIL,
          BUSY_RETRY_AFTER_SECONDS);
      return;
    }
    filterChain.doFilter(request, response);
  }

  /**
   * Writes a refusal that must not be cached.
   *
   * @param request the request, marked with the outcome
   * @param response the response
   * @param outcome the outcome
   * @param status the status
   * @param code the problem code
   * @param detail the problem detail
   * @param retryAfterSeconds the {@code Retry-After}
   * @throws IOException if the body cannot be written
   */
  private void refuse(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull PublicCatalogOutcome outcome,
      @NotNull HttpStatus status,
      @NotNull String code,
      @NotNull String detail,
      long retryAfterSeconds)
      throws IOException {
    outcome.mark(request);
    response.setHeader(HttpHeaders.CACHE_CONTROL, PublicCatalogSwitchFilter.NO_STORE);
    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
    ProblemResponseWriter.write(
        response, objectMapper, loggingProperties, status, status.getReasonPhrase(), code, detail);
  }
}
