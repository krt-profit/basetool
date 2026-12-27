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
import de.greluc.krt.profit.basetool.ingest.config.ExchangeLimitProperties;
import de.greluc.krt.profit.basetool.ingest.config.LoggingProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.contract.TradeRouteRefusal;
import de.greluc.krt.profit.basetool.ingest.edge.RateLimitBuckets;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeAnswerCode;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.problem.ProblemResponseWriter;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistry;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * The exchange's limits, after the registry gate (REQ-XCH-023, REQ-CATX-014): a per-minute bucket
 * per client and one per client and member in-process, an hourly bucket for the account check, and
 * a daily write quota in Redis. A catalogue read is held to the catalogue buckets alone and a page
 * read to the daily transfer cap in Redis. A limited request is {@code 429 RATE_LIMITED} or {@code
 * 429 QUOTA_EXCEEDED} with {@code Retry-After}; every admitted answer carries {@code RateLimit} and
 * {@code RateLimit-Policy} for the member's bucket of its kind. The catalogue transfers a request
 * counted are given back once its answer is not a {@code 200}.
 */
public class ExchangeLimitFilter extends OncePerRequestFilter {

  /** The response header naming the member bucket's state. */
  public static final String RATE_LIMIT = "RateLimit";

  /** The response header naming the member bucket's policy. */
  public static final String RATE_LIMIT_POLICY = "RateLimit-Policy";

  /** What a client waits before retrying when the quota cannot be counted. */
  static final String UNAVAILABLE_RETRY_AFTER_SECONDS = "30";

  private static final Duration MINUTE = Duration.ofMinutes(1);
  private static final Duration HOUR = Duration.ofHours(1);

  private final ExchangeLimitProperties properties;
  private final ExchangeQuotas quotas;
  private final ExchangeCatalogTransfers catalogTransfers;
  private final ExchangeRefusals refusals;
  private final ObjectMapper objectMapper;
  private final LoggingProperties loggingProperties;
  private final MeterRegistry meterRegistry;
  private final Map<String, Bucket> buckets;

  /**
   * Creates the filter.
   *
   * @param properties the default limits
   * @param quotas the daily write counters
   * @param catalogTransfers the daily catalogue transfer counters
   * @param refusals counts the refusals
   * @param objectMapper writes the problems
   * @param loggingProperties names the correlation id
   * @param meterRegistry counts the errors
   */
  public ExchangeLimitFilter(
      @NotNull ExchangeLimitProperties properties,
      @NotNull ExchangeQuotas quotas,
      @NotNull ExchangeCatalogTransfers catalogTransfers,
      @NotNull ExchangeRefusals refusals,
      @NotNull ObjectMapper objectMapper,
      @NotNull LoggingProperties loggingProperties,
      @NotNull MeterRegistry meterRegistry) {
    this.properties = properties;
    this.quotas = quotas;
    this.catalogTransfers = catalogTransfers;
    this.refusals = refusals;
    this.objectMapper = objectMapper;
    this.loggingProperties = loggingProperties;
    this.meterRegistry = meterRegistry;
    this.buckets = RateLimitBuckets.boundedLru(properties.trackedBuckets());
  }

  /**
   * Applies the limits to an admitted request and gives its counted catalogue transfers back when
   * it is not answered with a {@code 200}.
   *
   * @param request the request
   * @param response the response
   * @param filterChain the rest of the chain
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
    Optional<ExchangeRoutes.Route> route =
        ExchangeRoutes.find(request.getMethod(), request.getRequestURI());
    if (context == null || route.isEmpty()) {
      filterChain.doFilter(request, response);
      return;
    }
    boolean answeredOk = false;
    try {
      String domain = route.get().catalogDomain();
      boolean admitted =
          domain == null
              ? admit(context, route.get(), request, response)
              : admitCatalog(context, route.get(), domain, request, response);
      if (admitted) {
        filterChain.doFilter(request, response);
        answeredOk = response.getStatus() == HttpServletResponse.SC_OK;
      }
    } finally {
      if (!answeredOk) {
        catalogTransfers.refund(request);
      }
    }
  }

  /**
   * Applies the general limits: the member's and the client's minute bucket, the account check's
   * hourly bucket and, for a write, the daily write quota.
   *
   * @param context the admitted request
   * @param route the route it targets
   * @param request the request
   * @param response the response a refusal is written to
   * @return {@code true} when the request is within every limit
   * @throws IOException if writing a refusal fails
   */
  private boolean admit(
      @NotNull ExchangeRequestContext context,
      @NotNull ExchangeRoutes.Route route,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response)
      throws IOException {
    int memberLimit = orDefault(context.client().requestsPerMinute(), properties.memberPerMinute());
    ConsumptionProbe member =
        consume(
            "m|" + context.clientId() + "|" + context.member() + "|" + memberLimit, memberLimit);
    if (!member.isConsumed()) {
      rateLimited(context.clientId(), request, response, member);
      return false;
    }
    ConsumptionProbe client = consume("c|" + context.clientId(), properties.clientPerMinute());
    if (!client.isConsumed()) {
      rateLimited(context.clientId(), request, response, client);
      return false;
    }
    if (route.accountCheck()) {
      ConsumptionProbe check =
          bucket(
                  "a|" + context.clientId() + "|" + context.member(),
                  properties.accountChecksPerHour(),
                  HOUR)
              .tryConsumeAndReturnRemaining(1);
      if (!check.isConsumed()) {
        rateLimited(context.clientId(), request, response, check);
        return false;
      }
    }
    describe(response, memberLimit, member);
    if (route.startsTradeRouteJob()) {
      return withinJobCap(context, request, response);
    }
    return !route.write() || withinQuota(context, request, response);
  }

  /**
   * Applies the catalogue limits alone (REQ-CATX-014): the member's and the client's catalogue
   * minute bucket and, for a snapshot page, the daily transfer cap.
   *
   * @param context the admitted request
   * @param route the catalogue route it targets
   * @param domain the catalogue domain the route serves
   * @param request the request
   * @param response the response a refusal is written to
   * @return {@code true} when the request is within every catalogue limit
   * @throws IOException if writing a refusal fails
   */
  private boolean admitCatalog(
      @NotNull ExchangeRequestContext context,
      @NotNull ExchangeRoutes.Route route,
      @NotNull String domain,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response)
      throws IOException {
    ExchangeRegistry.Client registered = context.client();
    int memberLimit =
        orDefault(registered.catalogMemberRequestsPerMinute(), properties.catalogMemberPerMinute());
    int clientLimit =
        orDefault(registered.catalogClientRequestsPerMinute(), properties.catalogClientPerMinute());
    ConsumptionProbe member =
        consume(
            "km|" + context.clientId() + "|" + context.member() + "|" + memberLimit, memberLimit);
    if (!member.isConsumed()) {
      rateLimited(context.clientId(), request, response, member);
      return false;
    }
    ConsumptionProbe client = consume("kc|" + context.clientId() + "|" + clientLimit, clientLimit);
    if (!client.isConsumed()) {
      rateLimited(context.clientId(), request, response, client);
      return false;
    }
    describe(response, memberLimit, member);
    String version = route.catalogVersion(request.getRequestURI());
    return version == null || withinTransfers(context, domain, version, request, response);
  }

  /**
   * Counts a write against the member's daily quota and notes the counter on the request as {@link
   * ExchangeQuotas#COUNTED}, so a later refusal can give the count back.
   *
   * @param context the admitted request
   * @param request the request the counter is noted on
   * @param response the response a refusal is written to
   * @return {@code true} when the write is within the quota
   * @throws IOException if writing a refusal fails
   */
  private boolean withinQuota(
      @NotNull ExchangeRequestContext context,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response)
      throws IOException {
    int limit = orDefault(context.client().writesPerDay(), properties.writesPerDay());
    long count;
    try {
      ExchangeQuotas.Counted counted = quotas.countWrite(context.clientId(), context.member());
      request.setAttribute(ExchangeQuotas.COUNTED, counted.key());
      count = counted.count();
    } catch (ExchangeUnavailableException _) {
      unavailable(
          context.clientId(),
          request,
          response,
          "The write quota cannot be counted; try again later.");
      return false;
    }
    if (count > limit) {
      quotaExceeded(context.clientId(), request, response, "The daily write quota is exhausted.");
      return false;
    }
    return true;
  }

  /**
   * Counts a trade-route job start and refuses it beyond the daily cap (REQ-TXCH-009).
   *
   * @param context the admitted request's client and member
   * @param request the request
   * @param response the response a refusal is written to
   * @return whether the job may start
   * @throws IOException if the refusal cannot be written
   */
  private boolean withinJobCap(
      @NotNull ExchangeRequestContext context,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response)
      throws IOException {
    long count;
    try {
      count = quotas.countTradeRouteJob(context.clientId(), context.member());
    } catch (ExchangeUnavailableException _) {
      unavailable(
          context.clientId(),
          request,
          response,
          "The trade-route job cap cannot be counted; try again later.");
      return false;
    }
    if (count > properties.tradeRouteJobsPerDay()) {
      TradeRouteRefusal refusal = TradeRouteRefusal.TRADE_ROUTE_DAILY_CAP;
      response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(quotas.secondsUntilTomorrow()));
      refuse(
          context.clientId(),
          request,
          response,
          refusal.getStatus(),
          refusal.name(),
          refusal.getDetail());
      return false;
    }
    return true;
  }

  /**
   * Counts the read of a snapshot page against the member's daily transfer cap of its domain: the
   * first read of a version on a UTC day is one transfer, each further read of it that day is free.
   *
   * @param context the admitted request
   * @param domain the catalogue domain
   * @param version the snapshot version the page belongs to
   * @param request the request a counted transfer is noted on
   * @param response the response a refusal is written to
   * @return {@code true} when the read is within the cap
   * @throws IOException if writing a refusal fails
   */
  private boolean withinTransfers(
      @NotNull ExchangeRequestContext context,
      @NotNull String domain,
      @NotNull String version,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response)
      throws IOException {
    int limit =
        orDefault(context.client().catalogTransfersPerDay(), properties.catalogTransfersPerDay());
    ExchangeCatalogTransfers.Scope scope =
        new ExchangeCatalogTransfers.Scope(
            context.clientId(), context.member(), domain, ExchangeRoutes.CATALOG_MEMBER_VARIANT);
    ExchangeCatalogTransfers.Admission admission;
    try {
      admission = catalogTransfers.admitVersion(request, scope, version, limit);
    } catch (ExchangeUnavailableException _) {
      unavailable(
          context.clientId(),
          request,
          response,
          "The catalogue transfers cannot be counted; try again later.");
      return false;
    }
    if (admission == ExchangeCatalogTransfers.Admission.EXHAUSTED) {
      quotaExceeded(
          context.clientId(), request, response, "The daily catalogue transfer cap is exhausted.");
      return false;
    }
    return true;
  }

  /**
   * Gates admitted exchange requests only; the documents and everything outside are left alone.
   *
   * @param request the current request
   * @return {@code true} to bypass the limits
   */
  @Override
  protected boolean shouldNotFilter(@NotNull HttpServletRequest request) {
    return ExchangeTokenGateFilter.isUngated(request);
  }

  /**
   * Takes one token from a minute bucket.
   *
   * @param key the bucket key
   * @param capacity the tokens per minute
   * @return the probe of the take
   */
  private @NotNull ConsumptionProbe consume(@NotNull String key, int capacity) {
    return bucket(key, capacity, MINUTE).tryConsumeAndReturnRemaining(1);
  }

  /**
   * Returns the bucket of a key, creating it on first use.
   *
   * @param key the bucket key
   * @param capacity the tokens per period
   * @param period the refill period
   * @return the bucket
   */
  private @NotNull Bucket bucket(@NotNull String key, int capacity, @NotNull Duration period) {
    return buckets.computeIfAbsent(
        key, _ -> RateLimitBuckets.newBucket(capacity, capacity, period));
  }

  /**
   * Describes the member's minute bucket on an admitted answer.
   *
   * @param response the response
   * @param limit the bucket's capacity per minute
   * @param probe the bucket's probe of this request
   */
  private static void describe(
      @NotNull HttpServletResponse response, int limit, @NotNull ConsumptionProbe probe) {
    response.setHeader(RATE_LIMIT_POLICY, limit + ";w=60");
    response.setHeader(
        RATE_LIMIT,
        "limit="
            + limit
            + ", remaining="
            + probe.getRemainingTokens()
            + ", reset="
            + secondsUntilFull(limit, probe.getRemainingTokens()));
  }

  /**
   * Refuses a request over a per-period limit.
   *
   * @param client the admitted request's registry client id
   * @param request the refused request
   * @param response the response
   * @param probe the exhausted bucket's probe
   * @throws IOException if writing fails
   */
  private void rateLimited(
      @NotNull String client,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull ConsumptionProbe probe)
      throws IOException {
    long retryAfter =
        Math.max(1L, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1);
    response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter));
    refuse(
        client,
        request,
        response,
        HttpStatus.TOO_MANY_REQUESTS,
        ExchangeRefusals.RATE_LIMITED,
        "Too many requests; honour Retry-After.");
  }

  /**
   * Refuses a request over a daily limit until the next UTC day.
   *
   * @param client the admitted request's registry client id
   * @param request the refused request
   * @param response the response
   * @param detail the detail
   * @throws IOException if writing fails
   */
  private void quotaExceeded(
      @NotNull String client,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull String detail)
      throws IOException {
    response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(quotas.secondsUntilTomorrow()));
    refuse(
        client,
        request,
        response,
        HttpStatus.TOO_MANY_REQUESTS,
        ExchangeRefusals.QUOTA_EXCEEDED,
        detail);
  }

  /**
   * Refuses a request whose daily count cannot be taken, failing closed.
   *
   * @param client the admitted request's registry client id
   * @param request the refused request
   * @param response the response
   * @param detail the detail
   * @throws IOException if writing fails
   */
  private void unavailable(
      @NotNull String client,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull String detail)
      throws IOException {
    response.setHeader(HttpHeaders.RETRY_AFTER, UNAVAILABLE_RETRY_AFTER_SECONDS);
    refuse(
        client,
        request,
        response,
        HttpStatus.SERVICE_UNAVAILABLE,
        ExchangeRefusals.SERVICE_UNAVAILABLE,
        detail);
  }

  /**
   * Writes and counts one refusal and notes its code on the request as {@link ExchangeAnswerCode}.
   *
   * @param client the {@code client_id} label of the refused request
   * @param request the refused request
   * @param response the response
   * @param status the status
   * @param code the problem code
   * @param detail the detail
   * @throws IOException if writing fails
   */
  private void refuse(
      @NotNull String client,
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull HttpStatus status,
      @NotNull String code,
      @NotNull String detail)
      throws IOException {
    ExchangeAnswerCode.note(request, code);
    refusals.count(code, client);
    meterRegistry.counter(MetricNames.HTTP_ERROR, MetricNames.TAG_CODE, code).increment();
    ProblemResponseWriter.write(
        response, objectMapper, loggingProperties, status, "Refused", code, detail);
  }

  /**
   * Returns a registry override, or the default when the registry sets none.
   *
   * @param override the registry client's value, or {@code null}
   * @param fallback the gateway's default
   * @return the limit that applies
   */
  private static int orDefault(@Nullable Integer override, int fallback) {
    return override == null ? fallback : override;
  }

  /**
   * Estimates the seconds until a minute bucket is full again.
   *
   * @param capacity the bucket's capacity
   * @param remaining the tokens left
   * @return the seconds, zero when full
   */
  static long secondsUntilFull(int capacity, long remaining) {
    long missing = Math.max(0L, capacity - remaining);
    return (missing * MINUTE.toSeconds() + capacity - 1) / capacity;
  }
}
