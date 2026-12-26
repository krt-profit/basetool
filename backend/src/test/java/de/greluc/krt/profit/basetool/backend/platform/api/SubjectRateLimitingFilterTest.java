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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.kernel.AppProblemProperties;
import de.greluc.krt.profit.basetool.backend.kernel.ProblemResponseFactory;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests the per-subject budget (REQ-SEC-033): the key is the JWT {@code sub}, the surface is API
 * writes plus the SSE connect, and an anonymous caller is somebody else's problem.
 */
class SubjectRateLimitingFilterTest {

  private static final String MEASUREMENTS = "/api/v1/starmap/measurements";

  /**
   * The {@code app.rate-limit.*} keys the test configures, relative to that prefix; {@link
   * #newFilter()} binds them, so every other key keeps its production default.
   */
  private final Map<String, Object> config = new HashMap<>();

  /** The budgets of single operations {@link #newFilter()} is given. */
  private final List<SubjectBudget> ownBudgets = new ArrayList<>();

  private MeterRegistry meterRegistry;
  private SubjectRateLimitingFilter filter;

  @BeforeEach
  void setUp() {
    config.put("subject.capacity", 1);
    config.put("subject.refill-tokens", 1);
    config.put("subject.refill-period", "10m");
    meterRegistry = new SimpleMeterRegistry();
    filter = newFilter();
  }

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  /**
   * Builds a filter over the currently configured keys.
   *
   * @return a filter with an empty bucket cache.
   */
  private SubjectRateLimitingFilter newFilter() {
    AppProblemProperties problemProperties =
        new AppProblemProperties("https://profit-base.online/problems/");
    return new SubjectRateLimitingFilter(
        BoundProperties.bind(RateLimitProperties.class, config),
        ownBudgets,
        new StaticMessageSource(),
        new ProblemResponseFactory(problemProperties),
        new ObjectMapper(),
        meterRegistry);
  }

  /**
   * Puts an authenticated caller with the given subject into the security context.
   *
   * @param sub the JWT subject to authenticate as.
   */
  private static void authenticateAs(String sub) {
    Jwt jwt =
        new Jwt(
            "token-" + sub,
            Instant.now(),
            Instant.now().plusSeconds(300),
            Map.of("alg", "none"),
            Map.of("sub", sub));
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(jwt, java.util.List.of()));
  }

  /**
   * Sends one request through the filter.
   *
   * @param method the HTTP method.
   * @param uri the request URI.
   * @return the response the filter produced.
   * @throws Exception if the chain fails.
   */
  private MockHttpServletResponse send(String method, String uri) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
    request.setRequestURI(uri);
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, new MockFilterChain());
    return response;
  }

  @Test
  @DisplayName("a second write from the same subject is refused once the budget is spent")
  void secondWriteFromTheSameSubjectIsRefused() throws Exception {
    authenticateAs("member-a");

    assertEquals(200, send("POST", "/api/v1/missions").getStatus());
    MockHttpServletResponse rejected = send("POST", "/api/v1/missions");

    assertEquals(429, rejected.getStatus());
    assertTrue(
        rejected.getContentAsString().contains("RATE_LIMIT_EXCEEDED"),
        "the body must carry the stable code the frontend switches on");
    assertEquals("0", rejected.getHeader("X-Rate-Limit-Remaining"));
    assertTrue(
        Integer.parseInt(rejected.getHeader("X-Rate-Limit-Retry-After-Seconds")) >= 1,
        "a caller must be told when to come back");
  }

  @Test
  @DisplayName("the 429 carries a correlation id in body and header, and a Retry-After")
  void theRejectionCarriesACorrelationIdAndARetryAfter() throws Exception {
    authenticateAs("member-a");
    send("POST", "/api/v1/missions");

    MockHttpServletResponse rejected = send("POST", "/api/v1/missions");

    String header = rejected.getHeader("X-Correlation-Id");
    assertNotNull(header, "the refusal must echo X-Correlation-Id");
    assertFalse(header.isBlank());
    assertEquals(header, correlationIdOf(rejected));
    assertEquals(
        rejected.getHeader("X-Rate-Limit-Retry-After-Seconds"),
        rejected.getHeader(HttpHeaders.RETRY_AFTER),
        "Retry-After must state the same wait as the rate-limit header");
    assertTrue(Integer.parseInt(rejected.getHeader(HttpHeaders.RETRY_AFTER)) >= 1);
  }

  @Test
  @DisplayName("the 429 reuses a correlation id already bound to the request")
  void theRejectionReusesABoundCorrelationId() throws Exception {
    authenticateAs("member-a");
    send("POST", "/api/v1/missions");
    MDC.put("correlationId", "cid-bound-before");
    try {
      MockHttpServletResponse rejected = send("POST", "/api/v1/missions");

      assertEquals("cid-bound-before", rejected.getHeader("X-Correlation-Id"));
      assertEquals("cid-bound-before", correlationIdOf(rejected));
    } finally {
      MDC.remove("correlationId");
    }
  }

  /**
   * Reads the body's {@code correlationId}; the plain mapper this test hands the filter nests the
   * problem's extension members under {@code properties}, where Spring's mapper flattens them.
   *
   * @param response the refusal
   * @return the correlation id, or {@code null} when the body carries none
   * @throws Exception if the body cannot be read
   */
  private static String correlationIdOf(MockHttpServletResponse response) throws Exception {
    JsonNode body = new ObjectMapper().readTree(response.getContentAsString());
    JsonNode flat = body.path("correlationId");
    return flat.isMissingNode()
        ? body.path("properties").path("correlationId").asString(null)
        : flat.asString(null);
  }

  @Test
  void differentSubjectsDoNotShareABucket() throws Exception {
    authenticateAs("member-a");
    assertEquals(200, send("POST", "/api/v1/missions").getStatus());
    assertEquals(429, send("POST", "/api/v1/missions").getStatus());

    authenticateAs("member-b");
    assertEquals(200, send("POST", "/api/v1/missions").getStatus());
  }

  @Test
  void ordinaryReadsAreLeftToThePerIpBudget() throws Exception {
    authenticateAs("member-a");

    for (int i = 0; i < 5; i++) {
      assertEquals(200, send("GET", "/api/v1/missions").getStatus(), "reads must not spend tokens");
    }
  }

  @Test
  @DisplayName("the SSE connect is covered, because it holds a server-side resource open")
  void theSseConnectSpendsFromTheSameBudget() throws Exception {
    authenticateAs("member-a");

    assertEquals(200, send("GET", "/api/v1/notifications/stream").getStatus());
    assertEquals(429, send("GET", "/api/v1/notifications/stream").getStatus());
  }

  @Test
  void anEncodedSpellingCannotShedTheBudget() throws Exception {
    authenticateAs("member-a");

    assertEquals(200, send("POST", "/%61pi/v1/missions").getStatus());
    assertEquals(429, send("POST", "/%61pi/v1/missions").getStatus());
  }

  @Test
  void anonymousCallersPassThrough() throws Exception {
    for (int i = 0; i < 5; i++) {
      assertEquals(200, send("POST", "/api/v1/orders/items").getStatus());
    }
  }

  @Test
  void disablingTheSubjectBudgetLeavesTheRequestUntouched() throws Exception {
    config.put("subject.enabled", false);
    filter = newFilter();
    authenticateAs("member-a");

    assertEquals(200, send("POST", "/api/v1/missions").getStatus());
    assertEquals(200, send("POST", "/api/v1/missions").getStatus());
  }

  @Test
  void rejectionsAreCountedUnderTheBoundedSubjectLabel() throws Exception {
    authenticateAs("member-a");
    send("POST", "/api/v1/missions");
    send("POST", "/api/v1/missions");

    assertEquals(
        1.0d,
        meterRegistry
            .get(MetricNames.RATELIMIT_REJECTIONS)
            .tag(MetricNames.TAG_BUCKET, MetricNames.BUCKET_SUBJECT)
            .counter()
            .count(),
        "the label is the bounded literal, never the subject itself");
    assertEquals(
        2.0d,
        meterRegistry
            .get(MetricNames.RATELIMIT_REQUESTS)
            .tag(MetricNames.TAG_BUCKET, MetricNames.BUCKET_SUBJECT)
            .counter()
            .count(),
        "every attempt is counted, so rejections/requests is the per-subject rejection ratio");
  }

  /**
   * Gives the export budget two tokens per ten minutes, so the tests can tell its bucket from the
   * one-token write bucket of {@link #setUp()}.
   */
  private void withExportBudgetOfTwo() {
    config.put("subject.export.capacity", 2);
    config.put("subject.export.refill-tokens", 2);
    config.put("subject.export.refill-period", "10m");
    filter = newFilter();
  }

  @Test
  @DisplayName("an export beyond the export budget is refused although it is a GET")
  void exportsBeyondTheExportBudgetAreRefused() throws Exception {
    withExportBudgetOfTwo();
    authenticateAs("member-a");

    assertEquals(200, send("GET", "/api/v1/users/me/export").getStatus());
    assertEquals(200, send("GET", "/api/v1/users/me/export/pdf").getStatus());
    MockHttpServletResponse rejected =
        send("GET", "/api/v1/bank/accounts/" + java.util.UUID.randomUUID() + "/statement");

    assertEquals(429, rejected.getStatus());
    assertTrue(rejected.getContentAsString().contains("RATE_LIMIT_EXCEEDED"));
    assertEquals(
        "2",
        rejected.getHeader("X-Rate-Limit-Limit"),
        "the header reports the budget that refused, not the write budget");
  }

  @Test
  void everyExportFamilyIsCovered() throws Exception {
    config.put("subject.export.capacity", 1);
    config.put("subject.export.refill-tokens", 1);
    config.put("subject.export.refill-period", "10m");
    String[] exports = {
      "/api/v1/users/me/export",
      "/api/v1/users/admin/u/export/pdf",
      "/api/v1/audit/BANK/export.json",
      "/api/v1/bank/admin/audit/export",
      "/api/v1/bank/org-units/accounts/a/statement",
      "/api/v1/bank/export/three-month-report",
      "/api/v1/orders/o/item-handovers/h/report",
      "/api/v1/orders/o/handovers/h/report",
    };
    for (String uri : exports) {
      filter = newFilter();
      authenticateAs("member-a");
      assertEquals(200, send("GET", uri).getStatus(), uri);
      assertEquals(429, send("GET", uri).getStatus(), uri + " must spend from the export budget");
    }
  }

  @Test
  void exportsAndWritesDoNotShareABucket() throws Exception {
    withExportBudgetOfTwo();
    authenticateAs("member-a");

    assertEquals(200, send("GET", "/api/v1/bank/export/three-month-report").getStatus());
    assertEquals(200, send("GET", "/api/v1/bank/export/three-month-report").getStatus());
    assertEquals(429, send("GET", "/api/v1/bank/export/three-month-report").getStatus());

    assertEquals(200, send("POST", "/api/v1/missions").getStatus());
  }

  @Test
  @DisplayName("an export that is also a write spends from both budgets")
  void aPostExportSpendsFromBothBudgets() throws Exception {
    withExportBudgetOfTwo();
    authenticateAs("member-a");

    assertEquals(200, send("POST", "/api/v1/orders/o/handovers/report/preview").getStatus());
    assertEquals(429, send("POST", "/api/v1/missions").getStatus());
    assertEquals(200, send("GET", "/api/v1/users/me/export").getStatus());
  }

  @Test
  void ordinaryReadsStillSpendNothingNextToTheExportBudget() throws Exception {
    withExportBudgetOfTwo();
    authenticateAs("member-a");

    for (int i = 0; i < 5; i++) {
      assertEquals(200, send("GET", "/api/v1/bank/accounts").getStatus());
      assertEquals(200, send("GET", "/api/v1/catalog/admin/sync-reports").getStatus());
    }
  }

  @Test
  void anEncodedExportSpellingCannotShedTheExportBudget() throws Exception {
    withExportBudgetOfTwo();
    authenticateAs("member-a");

    assertEquals(200, send("GET", "/api/v1/users/me/%65xport").getStatus());
    assertEquals(200, send("GET", "/api/v1/users/me/%65xport").getStatus());
    assertEquals(429, send("GET", "/api/v1/users/me/%65xport").getStatus());
  }

  @Test
  void disablingTheExportBudgetLeavesExportsToThePerIpBudget() throws Exception {
    withExportBudgetOfTwo();
    config.put("subject.export.enabled", false);
    filter = newFilter();
    authenticateAs("member-a");

    for (int i = 0; i < 5; i++) {
      assertEquals(200, send("GET", "/api/v1/users/me/export").getStatus());
    }
  }

  @Test
  void exportRejectionsAreCountedUnderTheirOwnBoundedLabel() throws Exception {
    withExportBudgetOfTwo();
    authenticateAs("member-a");
    for (int i = 0; i < 3; i++) {
      send("GET", "/api/v1/users/me/export");
    }

    assertEquals(
        1.0d,
        meterRegistry
            .get(MetricNames.RATELIMIT_REJECTIONS)
            .tag(MetricNames.TAG_BUCKET, MetricNames.BUCKET_SUBJECT_EXPORT)
            .counter()
            .count());
    assertEquals(
        3.0d,
        meterRegistry
            .get(MetricNames.RATELIMIT_REQUESTS)
            .tag(MetricNames.TAG_BUCKET, MetricNames.BUCKET_SUBJECT_EXPORT)
            .counter()
            .count());
  }

  @Test
  @DisplayName("the 61st call of an operation with a budget of 60 is refused with Retry-After")
  void anOperationSpendsFromItsOwnBudget() throws Exception {
    withMeasuringBudgetOf60();
    authenticateAs("member-a");

    for (int call = 0; call < 60; call++) {
      assertEquals(200, send("POST", MEASUREMENTS).getStatus());
    }
    MockHttpServletResponse rejected = send("POST", MEASUREMENTS);

    assertEquals(429, rejected.getStatus());
    assertNotNull(rejected.getHeader(HttpHeaders.RETRY_AFTER));
    assertEquals("60", rejected.getHeader("X-Rate-Limit-Limit"));
    assertEquals(1.0d, rejectionsOf("subject_measure"));
    authenticateAs("member-b");
    assertEquals(200, send("POST", MEASUREMENTS).getStatus());
  }

  @Test
  @DisplayName("an operation with a budget of its own never spends from the write budget")
  void anOwnBudgetLeavesTheWriteBudgetAlone() throws Exception {
    withMeasuringBudgetOf60();
    authenticateAs("member-a");

    for (int call = 0; call < 61; call++) {
      send("POST", MEASUREMENTS);
    }

    assertEquals(200, send("POST", "/api/v1/missions").getStatus());
    assertEquals(429, send("POST", "/api/v1/missions").getStatus());
    assertEquals(1.0d, rejectionsOf(MetricNames.BUCKET_SUBJECT));
  }

  @Test
  @DisplayName("an own budget covers the encoded path, and only its method and path")
  void anOwnBudgetCoversItsOperationAlone() throws Exception {
    withMeasuringBudgetOf60();
    authenticateAs("member-a");

    assertEquals(200, send("POST", "/api/v1/starmap/%6Deasurements").getStatus());
    assertEquals(200, send("GET", MEASUREMENTS).getStatus());
    assertEquals(200, send("PUT", MEASUREMENTS).getStatus());

    assertEquals(1.0d, attemptsOf("subject_measure"));
    assertEquals(1.0d, attemptsOf(MetricNames.BUCKET_SUBJECT));
  }

  private void withMeasuringBudgetOf60() {
    ownBudgets.add(
        new SubjectBudget(
            "subject_measure",
            HttpMethod.POST,
            PathPatternParser.defaultInstance.parse(MEASUREMENTS),
            60,
            Duration.ofDays(1)));
    filter = newFilter();
  }

  private double rejectionsOf(String bucket) {
    return countOf(MetricNames.RATELIMIT_REJECTIONS, bucket);
  }

  private double attemptsOf(String bucket) {
    return countOf(MetricNames.RATELIMIT_REQUESTS, bucket);
  }

  private double countOf(String meter, String bucket) {
    return meterRegistry.get(meter).tag(MetricNames.TAG_BUCKET, bucket).counter().count();
  }
}
