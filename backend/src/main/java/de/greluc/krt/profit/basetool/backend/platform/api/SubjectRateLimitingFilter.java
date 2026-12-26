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

package de.greluc.krt.profit.basetool.backend.platform.api;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import de.greluc.krt.profit.basetool.backend.kernel.CoreProblemCode;
import de.greluc.krt.profit.basetool.backend.kernel.ProblemResponseFactory;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.server.PathContainer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.databind.ObjectMapper;

/**
 * Bounds how hard one authenticated account can drive the API, keyed on the JWT {@code sub}
 * (REQ-SEC-033).
 *
 * <p>Every {@code /api/**} write and the notification and live-sync stream connects share one
 * per-subject bucket; export, statement, report and PDF endpoints ({@link #EXPORT_SEGMENTS}) spend
 * from a separate, tighter bucket, and an export that is also a write spends from both. An
 * operation with a {@link SubjectBudget} spends from that one and not from the write bucket. Other
 * reads and anonymous requests pass through to the per-IP limiter.
 */
@Slf4j
public class SubjectRateLimitingFilter extends OncePerRequestFilter {

  /** Stable machine-readable code on the problem body, shared with the per-IP limiter. */
  static final String CODE_RATE_LIMIT_EXCEEDED = CoreProblemCode.RATE_LIMIT_EXCEEDED.code();

  /** The paginated, mutating surface this filter guards. */
  private static final PathPattern API_SCOPE = PathPatternParser.defaultInstance.parse("/api/**");

  /** The one read that is not cheap: it holds a server-side emitter open for the caller. */
  static final PathPattern SSE_CONNECT =
      PathPatternParser.defaultInstance.parse("/api/v1/notifications/stream");

  /**
   * Path segments that mark an expensive document-rendering endpoint: any {@code /api/**} path
   * carrying one of them, compared decoded, spends from the export budget.
   */
  static final Set<String> EXPORT_SEGMENTS =
      Set.of("export", "export.json", "statement", "report", "pdf", "three-month-report");

  /** Header echoing the problem body's correlation id, matching the other filter-level problems. */
  private static final String CORRELATION_ID_HEADER = "X-Correlation-Id";

  /** Rounds a refill wait up to whole seconds, so a client never retries before the token. */
  private static final long NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1);

  private final RateLimitProperties properties;
  private final MessageSource messageSource;
  private final ProblemResponseFactory problemResponseFactory;
  private final ObjectMapper objectMapper;
  private final MeterRegistry meterRegistry;

  /** The bucket every API write and the stream connect share. */
  private final SubjectBuckets writes;

  /** The bucket of the exports. */
  private final SubjectBuckets exports;

  /** The buckets of the operations that have a budget of their own. */
  private final Map<SubjectBudget, SubjectBuckets> ownBuckets;

  /**
   * Builds the filter and its bounded bucket caches.
   *
   * @param properties supplies the write and the export budget; never {@code null}.
   * @param ownBudgets the budgets single operations have of their own.
   * @param messageSource localizes the 429 title and detail.
   * @param problemResponseFactory builds the RFC 7807 body.
   * @param objectMapper serialises that body.
   * @param meterRegistry carries the attempt and rejection counters.
   */
  public SubjectRateLimitingFilter(
      @NotNull RateLimitProperties properties,
      @NotNull List<SubjectBudget> ownBudgets,
      @NotNull MessageSource messageSource,
      @NotNull ProblemResponseFactory problemResponseFactory,
      @NotNull ObjectMapper objectMapper,
      @NotNull MeterRegistry meterRegistry) {
    this.properties = properties;
    this.messageSource = messageSource;
    this.problemResponseFactory = problemResponseFactory;
    this.objectMapper = objectMapper;
    this.meterRegistry = meterRegistry;
    RateLimitProperties.Subject write = properties.subject();
    this.writes =
        new SubjectBuckets(
            MetricNames.BUCKET_SUBJECT,
            write.capacity(),
            write.refillTokens(),
            write.refillPeriod());
    RateLimitProperties.Export export = write.export();
    this.exports =
        new SubjectBuckets(
            MetricNames.BUCKET_SUBJECT_EXPORT,
            export.capacity(),
            export.refillTokens(),
            export.refillPeriod());
    this.ownBuckets =
        ownBudgets.stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    Function.identity(),
                    budget ->
                        new SubjectBuckets(
                            budget.bucket(),
                            budget.requests(),
                            budget.requests(),
                            budget.period())));
  }

  /**
   * Restricts the filter to the surface the budget is for.
   *
   * <p>The scope is matched against the <b>decoded</b> path (REQ-SEC-029): {@code getRequestURI()}
   * is percent-encoded, so an encoded spelling must not shed the budget.
   *
   * @param request the incoming request.
   * @return {@code true} when the request spends from no budget.
   */
  @Override
  protected boolean shouldNotFilter(@NotNull HttpServletRequest request) {
    if (!properties.enabled() || !properties.subject().enabled()) {
      return true;
    }
    String uri = request.getRequestURI();
    if (uri == null) {
      return true;
    }
    PathContainer path = PathContainer.parsePath(uri);
    return !API_SCOPE.matches(path) || budgetsOf(request.getMethod(), path).isEmpty();
  }

  /**
   * Finds the budgets a request spends from.
   *
   * @param method the request method; may be {@code null} for a malformed request.
   * @param path the decoded-matchable request path, already known to be under {@code /api/**}.
   * @return the budgets in the order they are asked; none for an ordinary read.
   */
  @NotNull
  private List<SubjectBuckets> budgetsOf(String method, @NotNull PathContainer path) {
    List<SubjectBuckets> budgets = new ArrayList<>();
    if (spendsFromExportBudget(path)) {
      budgets.add(exports);
    }
    List<SubjectBuckets> own =
        method == null
            ? List.of()
            : ownBuckets.entrySet().stream()
                .filter(entry -> entry.getKey().covers(method, path))
                .map(Map.Entry::getValue)
                .toList();
    budgets.addAll(own);
    if (own.isEmpty() && spendsFromWriteBudget(method, path)) {
      budgets.add(writes);
    }
    return budgets;
  }

  /**
   * Whether a request spends from the shared write/SSE bucket.
   *
   * @param method the request method; may be {@code null} for a malformed request.
   * @param path the decoded-matchable request path, already known to be under {@code /api/**}.
   * @return {@code true} for an API write or the stream connect.
   */
  private static boolean spendsFromWriteBudget(String method, @NotNull PathContainer path) {
    return isWrite(method) || SSE_CONNECT.matches(path);
  }

  /**
   * Whether a request spends from the export bucket: the budget is switched on and the path is an
   * export by {@link #isExportPath(PathContainer)}.
   *
   * @param path the decoded-matchable request path, already known to be under {@code /api/**}.
   * @return {@code true} when the export budget applies to this path.
   */
  private boolean spendsFromExportBudget(@NotNull PathContainer path) {
    return properties.subject().export().enabled() && isExportPath(path);
  }

  /**
   * Answers whether a path names a document-rendering endpoint: one of its segments, decoded and
   * stripped of matrix parameters, is in {@link #EXPORT_SEGMENTS}.
   *
   * @param path the request path.
   * @return {@code true} when any segment marks an export.
   */
  static boolean isExportPath(@NotNull PathContainer path) {
    return path.elements().stream()
        .filter(PathContainer.PathSegment.class::isInstance)
        .map(PathContainer.PathSegment.class::cast)
        .anyMatch(segment -> EXPORT_SEGMENTS.contains(segment.valueToMatch()));
  }

  @Override
  protected void doFilterInternal(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull FilterChain chain)
      throws ServletException, IOException {
    Optional<String> subject =
        AuthenticatedSubject.of(SecurityContextHolder.getContext().getAuthentication());
    if (subject.isEmpty()) {
      chain.doFilter(request, response);
      return;
    }

    PathContainer path = PathContainer.parsePath(request.getRequestURI());
    for (SubjectBuckets budget : budgetsOf(request.getMethod(), path)) {
      if (!tryConsume(request, response, budget, subject.get())) {
        return;
      }
    }
    chain.doFilter(request, response);
  }

  /**
   * Spends one token of an account, counting the attempt, and writes the 429 when none is left.
   *
   * @param request the request being budgeted.
   * @param response the response, written only on a rejection.
   * @param budget the budget it spends from.
   * @param subject the account's JWT {@code sub}.
   * @return {@code true} when a token was spent and the request may continue.
   * @throws IOException if the rejection body cannot be written.
   */
  private boolean tryConsume(
      @NotNull HttpServletRequest request,
      @NotNull HttpServletResponse response,
      @NotNull SubjectBuckets budget,
      @NotNull String subject)
      throws IOException {
    ConsumptionProbe probe = budget.spend(subject);
    meterRegistry
        .counter(MetricNames.RATELIMIT_REQUESTS, MetricNames.TAG_BUCKET, budget.label)
        .increment();
    if (probe.isConsumed()) {
      return true;
    }
    reject(
        request,
        response,
        TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill() + NANOS_PER_SECOND - 1),
        budget);
    return false;
  }

  /**
   * Whether a method mutates.
   *
   * @param method the request method; may be {@code null} for a malformed request.
   * @return {@code true} for the four mutating verbs.
   */
  private static boolean isWrite(String method) {
    return HttpMethod.POST.matches(method)
        || HttpMethod.PUT.matches(method)
        || HttpMethod.PATCH.matches(method)
        || HttpMethod.DELETE.matches(method);
  }

  /**
   * Writes the 429, mirroring the per-IP limiter's header and body contract.
   *
   * @param request the refused request.
   * @param response the response to write.
   * @param retryAfterSeconds seconds until the subject's bucket refills enough for one more call.
   * @param budget the budget that refused; its capacity is reported as {@code X-Rate-Limit-Limit}.
   * @throws IOException if the body cannot be written.
   */
  private void reject(
      HttpServletRequest request,
      HttpServletResponse response,
      long retryAfterSeconds,
      SubjectBuckets budget)
      throws IOException {
    long retryAfter = Math.max(1, retryAfterSeconds);
    String correlationId = ProblemResponseFactory.correlationId();
    meterRegistry
        .counter(MetricNames.RATELIMIT_REJECTIONS, MetricNames.TAG_BUCKET, budget.label)
        .increment();
    log.warn(
        "Per-subject rate limit exceeded (bucket={}, capacity={} per {}, retryAfter={}s,"
            + " correlationId={})",
        budget.label,
        budget.capacity,
        budget.refillPeriod,
        retryAfter,
        correlationId);

    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setHeader("X-Rate-Limit-Limit", String.valueOf(budget.capacity));
    response.setHeader("X-Rate-Limit-Remaining", "0");
    response.setHeader("X-Rate-Limit-Retry-After-Seconds", String.valueOf(retryAfter));
    response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter));
    response.setHeader(CORRELATION_ID_HEADER, correlationId);
    Locale locale = request.getLocale();
    String title =
        messageSource.getMessage("problem.rate_limit.title", null, "Too Many Requests", locale);
    String detail =
        messageSource.getMessage(
            "problem.rate_limit.detail", new Object[] {retryAfter}, "Rate limit exceeded.", locale);
    ProblemDetail problem =
        problemResponseFactory.problem(
            HttpStatus.TOO_MANY_REQUESTS,
            title,
            detail,
            request.getRequestURI(),
            "rate-limit-exceeded",
            CODE_RATE_LIMIT_EXCEEDED,
            correlationId);
    response.getOutputStream().write(objectMapper.writeValueAsBytes(problem));
  }

  /** The token buckets of one budget, one per account (REQ-SEC-033). */
  private static final class SubjectBuckets {

    /** Hard cap on simultaneously tracked subjects, bounding the bucket map's footprint. */
    static final long MAX_TRACKED_SUBJECTS = 50_000L;

    /** Idle expiry of an account's bucket; a returning caller simply gets a fresh full budget. */
    private static final Duration EXPIRE_AFTER_ACCESS = Duration.ofHours(1);

    /** The bounded {@code bucket} metric label. */
    private final String label;

    /** The tokens an account may spend within the refill period. */
    private final int capacity;

    /** The refill window. */
    private final Duration refillPeriod;

    private final Bandwidth limit;

    private final Cache<String, Bucket> buckets =
        Caffeine.newBuilder()
            .expireAfterAccess(EXPIRE_AFTER_ACCESS)
            .maximumSize(MAX_TRACKED_SUBJECTS)
            .build();

    /**
     * Creates the buckets, none yet.
     *
     * @param label the bounded {@code bucket} metric label
     * @param capacity the tokens an account may spend within the refill period
     * @param refillTokens the tokens it gets back each refill period
     * @param refillPeriod the refill window
     */
    SubjectBuckets(
        @NotNull String label, int capacity, int refillTokens, @NotNull Duration refillPeriod) {
      this.label = label;
      this.capacity = capacity;
      this.refillPeriod = refillPeriod;
      this.limit =
          Bandwidth.builder().capacity(capacity).refillGreedy(refillTokens, refillPeriod).build();
    }

    /**
     * Takes one token from an account's bucket.
     *
     * @param subject the account's JWT {@code sub}
     * @return whether a token was left, and how long until the next one
     */
    @NotNull
    ConsumptionProbe spend(@NotNull String subject) {
      return buckets
          .get(subject, _ -> Bucket.builder().addLimit(limit).build())
          .tryConsumeAndReturnRemaining(1);
    }
  }
}
