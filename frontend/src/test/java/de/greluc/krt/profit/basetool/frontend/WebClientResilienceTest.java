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

package de.greluc.krt.profit.basetool.frontend;

import static org.junit.jupiter.api.Assertions.*;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@SpringBootTest
@TestPropertySource(
    properties = {
      "app.http.connect-timeout=200ms",
      "app.http.response-timeout=500ms",
      "app.http.read-timeout=500ms",
      "app.http.write-timeout=500ms",
      "resilience4j.retry.instances.backendApi.max-attempts=3",
      "resilience4j.retry.instances.backendApi.wait-duration=50ms",
      "resilience4j.circuitbreaker.instances.backendApi.sliding-window-size=2",
      "resilience4j.circuitbreaker.instances.backendApi.minimum-number-of-calls=2",
      "resilience4j.circuitbreaker.instances.backendApi.failure-rate-threshold=50",
      "resilience4j.circuitbreaker.instances.backendApi.permitted-number-of-calls-in-half-open-state=1",
      "resilience4j.circuitbreaker.instances.backendApi.wait-duration-in-open-state=1m",
      "resilience4j.timelimiter.instances.backendApi.timeout-duration=400ms",
      "resilience4j.bulkhead.instances.backendApi.max-concurrent-calls=10"
    })
class WebClientResilienceTest {

  private static final String FAILING = "/api/v1/ping";
  private static final String SLOW = "/api/v1/slow";
  private static final String THROTTLED = "/api/v1/throttled";

  private static final Map<Endpoint, AtomicInteger> REQUESTS = new ConcurrentHashMap<>();

  private static MockWebServer server;

  @Autowired private WebClient termsDocumentClient;

  @Autowired
  private de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendCallPolicy callPolicy;

  @Autowired private CircuitBreakerRegistry circuitBreakerRegistry;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @MockitoBean private OAuth2AuthorizedClientRepository authorizedClientRepository;

  @BeforeAll
  static void startServer() throws IOException {
    server = new MockWebServer();
    server.start(0);

    Dispatcher dispatcher =
        new Dispatcher() {
          @Override
          public MockResponse dispatch(RecordedRequest request) {
            String path = request.getPath();
            REQUESTS
                .computeIfAbsent(new Endpoint(request.getMethod(), path), _ -> new AtomicInteger())
                .incrementAndGet();
            if (FAILING.equals(path)) {
              return new MockResponse().setResponseCode(500).setBody("boom");
            }
            if (SLOW.equals(path)) {
              return new MockResponse()
                  .setBody("slow")
                  .setBodyDelay(1, java.util.concurrent.TimeUnit.SECONDS)
                  .setResponseCode(200);
            }
            if (THROTTLED.equals(path)) {
              return new MockResponse().setResponseCode(429).setBody("slow down");
            }
            return new MockResponse().setResponseCode(404);
          }
        };
    server.setDispatcher(dispatcher);
  }

  @DynamicPropertySource
  static void registerProps(DynamicPropertyRegistry registry) {
    registry.add("app.backend-url", () -> "http://localhost:" + server.getPort());
  }

  @AfterAll
  static void stopServer() throws IOException {
    if (server != null) {
      server.shutdown();
    }
  }

  /**
   * Closes the shared {@code backendApi} circuit breaker and clears its sliding window, so every
   * test starts from the same breaker state whatever ran before it.
   */
  @BeforeEach
  void resetCircuitBreaker() {
    circuitBreakerRegistry.circuitBreaker("backendApi").reset();
  }

  /**
   * Verifies that a GET answered with a 5xx reaches the backend once per retry attempt. The breaker
   * wraps the retry and records the three attempts as one call, so they cannot trip it.
   */
  @Test
  void retry_ShouldPerformMultipleAttempts_On5xx() {
    int before = requestCount("GET", FAILING);
    try {
      bodiless("GET", FAILING).block();
      fail("Expected exception due to 5xx");
    } catch (Exception ignored) {
    }
    int after = requestCount("GET", FAILING);
    assertEquals(before + 3, after, "WebClient should have retried the request");
  }

  /**
   * Verifies that two failed calls open the breaker and that the next call is short-circuited
   * without reaching the backend.
   */
  @Test
  void circuitBreaker_ShouldOpenAndShortCircuit_SubsequentCalls() {
    for (int i = 0; i < 2; i++) {
      try {
        bodiless("GET", FAILING).block();
        fail("Expected exception");
      } catch (Exception ignored) {
      }
    }
    int before = requestCount("GET", FAILING);
    try {
      bodiless("GET", FAILING).block();
      fail("Expected CallNotPermittedException");
    } catch (Exception e) {
      assertTrue(
          e.getCause() instanceof CallNotPermittedException
              || e instanceof CallNotPermittedException,
          "Expected circuit breaker to short-circuit the call");
    }
    int after = requestCount("GET", FAILING);
    assertEquals(before, after, "Request should have been short-circuited (no new backend hit)");
  }

  /**
   * Verifies that a 4xx client error (here a 429) is neither retried nor recorded as a
   * circuit-breaker failure (ADR-0077).
   */
  @Test
  void clientError4xx_IsNeitherRetriedNorTripsBreaker() {
    int beforeSingle = requestCount("GET", THROTTLED);
    try {
      bodiless("GET", THROTTLED).block();
      fail("Expected 429 TooManyRequests");
    } catch (Exception ignored) {
    }
    assertEquals(
        beforeSingle + 1,
        requestCount("GET", THROTTLED),
        "A 4xx must not be retried (one backend hit, not two)");

    for (int i = 0; i < 8; i++) {
      try {
        bodiless("GET", THROTTLED).block();
      } catch (Exception ignored) {
      }
    }
    int beforeFinal = requestCount("GET", THROTTLED);
    try {
      bodiless("GET", THROTTLED).block();
      fail("Expected 429 TooManyRequests, not a circuit-breaker short-circuit");
    } catch (Exception e) {
      assertFalse(
          e.getCause() instanceof CallNotPermittedException
              || e instanceof CallNotPermittedException,
          "A 4xx storm must not open the breaker");
    }
    assertEquals(
        beforeFinal + 1,
        requestCount("GET", THROTTLED),
        "After a 4xx storm the call must still reach the backend (breaker stayed CLOSED)");
  }

  /**
   * Verifies that the time limiter ends a slow read once its window passes on virtual time, after
   * the request has reached the backend.
   */
  @Test
  void timeLimiter_ShouldTimeoutSlowResponses() {
    assertSlowCallTimesOutOnVirtualTime("GET");
  }

  /**
   * Verifies that the time limiter in {@link
   * de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendCallPolicy#protect} also times out
   * state-changing HTTP verbs.
   */
  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "DELETE", "PATCH"})
  void timeLimiter_ShouldTimeoutSlowResponses_OnWriteVerbs(String method) {
    assertSlowCallTimesOutOnVirtualTime(method);
  }

  /**
   * Subscribes to a call of the slow endpoint on a virtual clock, waits until the backend has
   * received the request, then advances the clock past every time-limiter window and expects the
   * call to fail.
   *
   * @param method the HTTP verb of the call
   */
  private void assertSlowCallTimesOutOnVirtualTime(String method) {
    int before = requestCount(method, SLOW);
    StepVerifier.withVirtualTime(() -> text(method, SLOW))
        .expectSubscription()
        .then(() -> awaitRequestCount(method, SLOW, before + 1))
        .thenAwait(Duration.ofSeconds(10))
        .expectError()
        .verify(Duration.ofSeconds(10));
  }

  /**
   * Waits on the wall clock until the mock backend has received {@code expected} requests with this
   * method and path.
   *
   * @param method the HTTP verb
   * @param path the request path
   * @param expected the request count to reach
   */
  private static void awaitRequestCount(String method, String path, int expected) {
    long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
    while (requestCount(method, path) < expected) {
      if (System.nanoTime() > deadline) {
        fail("A " + method + " request should have reached the backend");
      }
      LockSupport.parkNanos(Duration.ofMillis(5).toNanos());
    }
  }

  /**
   * Verifies that {@link
   * de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendCallPolicy#protect} sends a
   * state-changing request that receives a 5xx exactly once, since retries apply only to idempotent
   * verbs.
   */
  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "DELETE", "PATCH"})
  void write5xx_IsAttemptedOnce_NotRetried(String method) {
    int before = requestCount(method, FAILING);
    try {
      bodiless(method, FAILING).block();
      fail("Expected 5xx for " + method);
    } catch (Exception ignored) {
    }
    assertEquals(
        before + 1,
        requestCount(method, FAILING),
        method + " must be attempted exactly once on a 5xx (writes are never retried)");
  }

  /**
   * Returns how many requests with this method and path the mock backend has received, so a test
   * counts only its own requests and not a late one of another test.
   *
   * @param method the HTTP verb
   * @param path the request path
   * @return the number of matching requests received so far
   */
  private static int requestCount(String method, String path) {
    AtomicInteger count = REQUESTS.get(new Endpoint(method, path));
    return count == null ? 0 : count.get();
  }

  private Mono<org.springframework.http.ResponseEntity<Void>> bodiless(String method, String uri) {
    HttpMethod verb = HttpMethod.valueOf(method);
    return callPolicy.protect(
        verb,
        Mono.defer(() -> termsDocumentClient.method(verb).uri(uri).retrieve().toBodilessEntity()),
        null,
        true);
  }

  private Mono<String> text(String method, String uri) {
    HttpMethod verb = HttpMethod.valueOf(method);
    return callPolicy.protect(
        verb,
        Mono.defer(
            () -> termsDocumentClient.method(verb).uri(uri).retrieve().bodyToMono(String.class)),
        null,
        true);
  }

  /**
   * Identifies the requests of one HTTP verb to one path of the mock backend.
   *
   * @param method the HTTP verb
   * @param path the request path
   */
  private record Endpoint(String method, String path) {}
}
