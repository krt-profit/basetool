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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ReauthenticationRequiredException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.SessionGateRefusalException;
import de.greluc.krt.profit.basetool.frontend.kernel.security.GatePageRequest;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.slf4j.Logger;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Unit tests for {@link BackendErrorResponses}: the shared {@code problem+json} relay shape with
 * the named extension properties of the backend problem, and the {@link
 * BackendErrorResponses#relay(Logger, String, BackendErrorResponses.BackendCall)} wrapper's
 * success, {@code BackendServiceException} and generic-exception branches with their DEBUG vs ERROR
 * log levels.
 */
class BackendErrorResponsesTest {

  @Test
  @SuppressWarnings("unchecked")
  void propagate_relaysStatusCodeDetailAndCorrelationId() {
    BackendServiceException e =
        new BackendServiceException(
            "conflict", null, 409, "OPTIMISTIC_LOCK", "corr-1", List.of(), "row changed");

    ResponseEntity<Object> response = BackendErrorResponses.propagateBackendError(e);

    assertThat(response.getStatusCode().value()).isEqualTo(409);
    assertThat(response.getHeaders().getContentType())
        .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    Map<String, Object> body = (Map<String, Object>) response.getBody();
    assertThat(body)
        .containsEntry("status", 409)
        .containsEntry("code", "OPTIMISTIC_LOCK")
        .containsEntry("detail", "row changed")
        .containsEntry("correlationId", "corr-1");
  }

  @Test
  @SuppressWarnings("unchecked")
  void propagate_omitsBlankDetailAndCorrelationId() {
    BackendServiceException e =
        new BackendServiceException("boom", null, 500, "UNKNOWN", "", List.of(), null);

    ResponseEntity<Object> response = BackendErrorResponses.propagateBackendError(e);

    assertThat(response.getStatusCode().value()).isEqualTo(500);
    Map<String, Object> body = (Map<String, Object>) response.getBody();
    assertThat(body).containsOnlyKeys("status", "code");
  }

  @Test
  void propagate_relaysTheNamedScalarPropertiesOfTheBackendProblem() {
    BackendServiceException e =
        refusalWithBody(
            """
            {"code":"CATALOGUE_MATERIAL_RETIRED","entry":2,"retired":true,"nested":{"a":1}}
            """);

    ResponseEntity<Object> response =
        BackendErrorResponses.propagateBackendError(e, "entry", "retired", "nested", "absent");

    assertThat(bodyOf(response))
        .containsEntry("code", "CATALOGUE_MATERIAL_RETIRED")
        .containsEntry("entry", 2)
        .containsEntry("retired", true)
        .doesNotContainKeys("nested", "absent");
  }

  @Test
  void propagate_relaysNoPropertyFromABodyThatIsNoJson() {
    BackendServiceException e = refusalWithBody("<html>gateway</html>");

    ResponseEntity<Object> response = BackendErrorResponses.propagateBackendError(e, "entry");

    assertThat(bodyOf(response)).containsOnlyKeys("status", "code", "detail");
  }

  @Test
  void propagate_relaysAfterWhatTimeTheBackendTakesTheNextRequest() {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, "7");
    WebClientResponseException limited =
        new WebClientResponseException(
            429, "Too Many Requests", headers, new byte[0], StandardCharsets.UTF_8);

    ResponseEntity<Object> response =
        BackendErrorResponses.propagateBackendError(
            new BackendServiceException(
                "limited", limited, 429, "RATE_LIMIT_EXCEEDED", null, List.of(), null));

    assertThat(response.getStatusCode().value()).isEqualTo(429);
    assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("7");
    assertThat(
            BackendErrorResponses.propagateBackendError(refusalWithBody("{}"))
                .getHeaders()
                .containsHeader(HttpHeaders.RETRY_AFTER))
        .isFalse();
  }

  @Test
  void propagate_relaysNoPropertyWithoutABackendResponse() {
    BackendServiceException e =
        new BackendServiceException("down", null, 503, "UNKNOWN", null, List.of(), null);

    ResponseEntity<Object> response = BackendErrorResponses.propagateBackendError(e, "entry");

    assertThat(bodyOf(response)).containsOnlyKeys("status", "code");
  }

  /**
   * Copies a relayed problem body into a map AssertJ can check by key.
   *
   * @param response the relayed refusal
   * @return its body's properties by name
   */
  private static Map<Object, Object> bodyOf(ResponseEntity<Object> response) {
    return new LinkedHashMap<>((Map<?, ?>) Objects.requireNonNull(response.getBody()));
  }

  /**
   * Builds a backend refusal whose cause carries the given response body.
   *
   * @param responseBody the body the backend answered with
   * @return a 400 refusal with the code {@code CATALOGUE_MATERIAL_RETIRED}
   */
  private static BackendServiceException refusalWithBody(String responseBody) {
    WebClientResponseException response =
        new WebClientResponseException(
            400,
            "Bad Request",
            HttpHeaders.EMPTY,
            responseBody.getBytes(StandardCharsets.UTF_8),
            StandardCharsets.UTF_8);
    return new BackendServiceException(
        "refused", response, 400, "CATALOGUE_MATERIAL_RETIRED", null, List.of(), "retired");
  }

  @Test
  void relay_returnsActionResponseOnSuccessWithoutLogging() {
    Logger log = mock(Logger.class);

    ResponseEntity<Object> ok = ResponseEntity.ok("payload");
    ResponseEntity<Object> response = BackendErrorResponses.relay(log, "do thing", () -> ok);

    assertThat(response).isSameAs(ok);
    verifyNoInteractions(log);
  }

  @Test
  @SuppressWarnings("unchecked")
  void relay_propagatesBackendServiceExceptionAsProblemJsonAtDebug() {
    Logger log = mock(Logger.class);
    BackendServiceException e =
        new BackendServiceException(
            "conflict", null, 409, "OPTIMISTIC_LOCK", "corr-9", List.of(), "row changed");

    ResponseEntity<Object> response =
        BackendErrorResponses.relay(
            log,
            "update thing",
            () -> {
              throw e;
            });

    assertThat(response.getStatusCode().value()).isEqualTo(409);
    assertThat(response.getHeaders().getContentType())
        .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    Map<String, Object> body = (Map<String, Object>) response.getBody();
    assertThat(body)
        .containsEntry("code", "OPTIMISTIC_LOCK")
        .containsEntry("correlationId", "corr-9");
    verify(log)
        .debug(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq("update thing"),
            ArgumentMatchers.eq(HttpStatus.CONFLICT.value()),
            ArgumentMatchers.eq("conflict"));
  }

  @Test
  void relay_mapsGenericExceptionToEmpty500AtError() {
    Logger log = mock(Logger.class);
    RuntimeException boom = new IllegalStateException("boom");

    ResponseEntity<Object> response =
        BackendErrorResponses.relay(
            log,
            "risky thing",
            () -> {
              throw boom;
            });

    assertThat(response.getStatusCode().value()).isEqualTo(500);
    assertThat(response.getBody()).isNull();
    verify(log)
        .error(
            ArgumentMatchers.anyString(),
            ArgumentMatchers.eq("risky thing"),
            ArgumentMatchers.eq(boom));
  }

  /** The re-authentication signal reaches the global handler instead of becoming an empty 500. */
  @Test
  void relay_letsTheReauthenticationSignalThrough() {
    Logger log = mock(Logger.class);
    ReauthenticationRequiredException signal =
        new ReauthenticationRequiredException("token unusable", null);

    assertThatThrownBy(() ->
            BackendErrorResponses.relay(
                log,
                "risky thing",
                () -> {
                  throw signal;
                }))
        .isSameAs(signal);
    verifyNoInteractions(log);
  }

  /** A backend refusal reaches a status-reading caller with the backend's status. */
  @Test
  void withBackendStatus_rethrowsARefusalWithTheBackendStatus() {
    BackendServiceException refusal =
        new BackendServiceException("conflict", null, 409, "CONFLICT", null, List.of(), null);

    assertThatThrownBy(() ->
            BackendErrorResponses.withBackendStatus(() -> {
              throw refusal;
            }))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> assertThat(e.getStatusCode().value()).isEqualTo(409))
        .hasCause(refusal);
  }

  /** A refusal over a budget tells the caller how long to wait. */
  @Test
  void withBackendStatus_keepsTheWaitOfARefusal() {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, "42");
    WebClientResponseException answer =
        WebClientResponseException.create(429, "Too Many Requests", headers, new byte[0], null);

    assertThatThrownBy(() ->
            BackendErrorResponses.withBackendStatus(() -> {
              throw new BackendServiceException("refused", answer, 429);
            }))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> assertThat(e.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("42"));
  }

  /**
   * A session gate's refusal is never relayed as an ordinary problem: it reaches the global
   * handler, which discards the gate's cached verdict and answers with the gate's header
   * (ADR-0385).
   */
  @Test
  void relayPropagateAndWithBackendStatusLetASessionGatesRefusalThrough() {
    Logger log = mock(Logger.class);
    SessionGateRefusalException refusal = sessionGateRefusal();

    assertThatThrownBy(() ->
            BackendErrorResponses.relay(
                log,
                "update thing",
                () -> {
                  throw refusal;
                }))
        .isSameAs(refusal);
    assertThatThrownBy(() -> BackendErrorResponses.propagateBackendError(refusal))
        .isSameAs(refusal);
    assertThatThrownBy(() ->
            BackendErrorResponses.withBackendStatus(() -> {
              throw refusal;
            }))
        .isSameAs(refusal);
  }

  /** On a gate's own page the refusal is relayed like any other, so the page never hands off. */
  @Test
  @SuppressWarnings("unchecked")
  void onAGatesOwnPageASessionGatesRefusalIsRelayedAsAProblem() {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/gate/choice");
    GatePageRequest.mark(request);
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    try {
      ResponseEntity<Object> response =
          BackendErrorResponses.relay(
              mock(Logger.class),
              "choose",
              () -> {
                throw sessionGateRefusal();
              });

      assertThat(response.getStatusCode().value()).isEqualTo(403);
      assertThat((Map<String, Object>) response.getBody())
          .containsEntry("code", "ANY_GATE_REQUIRED");
    } finally {
      RequestContextHolder.resetRequestAttributes();
    }
  }

  /** A result and the re-authentication signal pass through {@code withBackendStatus} untouched. */
  @Test
  void withBackendStatus_passesResultAndReauthenticationThrough() {
    assertThat(BackendErrorResponses.withBackendStatus(() -> "ok")).isEqualTo("ok");
    ReauthenticationRequiredException signal =
        new ReauthenticationRequiredException("token unusable", null);

    assertThatThrownBy(() ->
            BackendErrorResponses.withBackendStatus(() -> {
              throw signal;
            }))
        .isSameAs(signal);
  }

  private static SessionGateRefusalException sessionGateRefusal() {
    return new SessionGateRefusalException("gated", null, 403, "ANY_GATE_REQUIRED", null, null);
  }
}
