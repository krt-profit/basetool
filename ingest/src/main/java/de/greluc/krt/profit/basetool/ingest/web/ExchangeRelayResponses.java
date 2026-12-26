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

package de.greluc.krt.profit.basetool.ingest.web;

import de.greluc.krt.profit.basetool.ingest.config.LoggingProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeSchemas;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeGateFilter;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeRequestContext;
import de.greluc.krt.profit.basetool.ingest.idempotency.ExchangeIdempotencyFilter;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.problem.Problems;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.relay.RefusalHints;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Relays the gateway's reads and single-body writes and shapes every answer a route sends: the
 * checked page request or body, a usable backend answer that holds its contract, and the problems
 * of a refusal (REQ-XCH-011, REQ-XCH-025).
 */
@Component
@RequiredArgsConstructor
class ExchangeRelayResponses {

  private static final Pattern CURSOR = Pattern.compile("^[A-Za-z0-9._:-]{1,128}$");

  private static final Pattern LIMIT = Pattern.compile("^[0-9]{1,4}$");

  /** Adds no query parameter beyond the paging ones. */
  static final Consumer<UriComponentsBuilder> NO_QUERY = _ -> {};

  private final ExchangeRelay relay;
  private final ExchangeAnswers answers;
  private final ExchangeSchemas schemas;
  private final LoggingProperties loggingProperties;

  /** Tells the seconds until the next UTC day for a refusal that waits for it. */
  private final ExchangeQuotas quotas;

  /**
   * Relays a read that takes no parameters and checks the answer.
   *
   * @param path the relayed path below the backend's relay prefix, for most routes the same as the
   *     route below {@code /exchange/v1}
   * @param responseSchema the answer's schema
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the answer or a problem
   */
  @NotNull
  ResponseEntity<?> read(
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return failed();
    }
    return relayed(
        relay.forward(
            HttpMethod.GET, ExchangeController.BACKEND + path, null, context, acceptLanguage),
        responseSchema,
        List.of(),
        context,
        request);
  }

  /**
   * Checks the paging parameters, relays a page request and checks the answer.
   *
   * @param path the route below {@code /exchange/v1}
   * @param responseSchema the page's schema
   * @param cursor the cursor, or {@code null}
   * @param limit the page size, or {@code null}
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @NotNull
  ResponseEntity<?> page(
      @NotNull String path,
      @NotNull String responseSchema,
      @Nullable String cursor,
      @Nullable String limit,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return page(
        path,
        responseSchema,
        NO_QUERY,
        cursor,
        limit,
        ExchangeController.PAGE_MAX_LIMIT,
        request,
        acceptLanguage);
  }

  /**
   * Checks the paging parameters, relays a page request with further checked query parameters and
   * checks the answer.
   *
   * @param path the route below {@code /exchange/v1}
   * @param responseSchema the page's schema
   * @param query further query parameters by name, already checked and safe to relay, added in name
   *     order
   * @param cursor the cursor, or {@code null}
   * @param limit the page size, or {@code null}
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @NotNull
  ResponseEntity<?> page(
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull Map<String, String> query,
      @Nullable String cursor,
      @Nullable String limit,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return page(
        path,
        responseSchema,
        builder -> new TreeMap<>(query).forEach(builder::queryParam),
        cursor,
        limit,
        ExchangeController.PAGE_MAX_LIMIT,
        request,
        acceptLanguage);
  }

  /**
   * Checks the paging parameters against a route's largest page, relays a page request with the
   * route's further checked query parameters and checks the answer.
   *
   * @param path the route below {@code /exchange/v1}
   * @param responseSchema the page's schema
   * @param query adds the route's further query parameters, already checked, to the relayed target
   * @param cursor the cursor, or {@code null}
   * @param limit the page size, or {@code null}
   * @param maxLimit the route's largest page size
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the page or a problem
   */
  @NotNull
  ResponseEntity<?> page(
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull Consumer<UriComponentsBuilder> query,
      @Nullable String cursor,
      @Nullable String limit,
      int maxLimit,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return failed();
    }
    Integer pageSize = limit == null ? null : pageSize(limit, maxLimit);
    if (limit != null && pageSize == null) {
      return schemaInvalid(
          List.of(
              new ExchangeSchemas.Violation("/limit", "must be an integer from 1 to " + maxLimit)));
    }
    if (cursor != null && !CURSOR.matcher(cursor).matches()) {
      return problem(
          HttpStatus.GONE.value(),
          ExchangeController.CURSOR_EXPIRED,
          "The cursor is not one the server issued.");
    }
    String target =
        backendTarget(
            path,
            query.andThen(builder -> {
              if (cursor != null) {
                builder.queryParam("cursor", cursor);
              }
              if (pageSize != null) {
                builder.queryParam("limit", pageSize);
              }
            }));
    return relayed(
        relay.forward(HttpMethod.GET, target, null, context, acceptLanguage),
        responseSchema,
        List.of(),
        context,
        request);
  }

  /**
   * The backend target of a relayed read: the route below the relay prefix with the given query
   * parameters, which the caller has checked, so the target needs no encoding.
   *
   * @param path the route below {@code /exchange/v1}
   * @param query adds the query parameters
   * @return the target path with its query
   */
  @NotNull
  static String backendTarget(@NotNull String path, @NotNull Consumer<UriComponentsBuilder> query) {
    UriComponentsBuilder builder = UriComponentsBuilder.fromPath(ExchangeController.BACKEND + path);
    query.accept(builder);
    return builder.build().toUriString();
  }

  /**
   * Checks a body, relays it and checks the answer, which reaches the client with {@code 200}.
   *
   * @param method the method on both sides
   * @param body the request body
   * @param requestSchema the body's schema
   * @param path the route below {@code /exchange/v1}
   * @param responseSchema the answer's schema
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the answer or a problem
   */
  @NotNull
  ResponseEntity<?> body(
      @NotNull HttpMethod method,
      @NotNull JsonNode body,
      @NotNull String requestSchema,
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return body(
        method, body, requestSchema, path, responseSchema, HttpStatus.OK, request, acceptLanguage);
  }

  /**
   * Checks a body, relays it and checks the answer, which reaches the client with the given status.
   *
   * @param method the method on both sides
   * @param body the request body
   * @param requestSchema the body's schema
   * @param path the route below {@code /exchange/v1}
   * @param responseSchema the answer's schema
   * @param success the status a usable answer reaches the client with
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the answer or a problem
   */
  @NotNull
  ResponseEntity<?> body(
      @NotNull HttpMethod method,
      @NotNull JsonNode body,
      @NotNull String requestSchema,
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull HttpStatus success,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return checkedBody(
        method, body, requestSchema, path, responseSchema, success, request, acceptLanguage, null);
  }

  /**
   * Checks a body, relays it with the client's {@code Idempotency-Key} and checks the answer, which
   * reaches the client with the given status; the backend keeps the key with what the write
   * created, so a retry after a lost answer finds it (REQ-BXCH-004).
   *
   * @param method the method on both sides
   * @param body the request body
   * @param requestSchema the body's schema
   * @param path the route below {@code /exchange/v1}
   * @param responseSchema the answer's schema
   * @param success the status a usable answer reaches the client with
   * @param request the admitted request, whose key the idempotency filter checked
   * @param acceptLanguage the caller's language
   * @return the answer or a problem
   */
  @NotNull
  ResponseEntity<?> keyedBody(
      @NotNull HttpMethod method,
      @NotNull JsonNode body,
      @NotNull String requestSchema,
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull HttpStatus success,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    return checkedBody(
        method,
        body,
        requestSchema,
        path,
        responseSchema,
        success,
        request,
        acceptLanguage,
        request.getHeader(ExchangeIdempotencyFilter.IDEMPOTENCY_KEY));
  }

  /**
   * Checks a body, relays it, with the client's key when one is given, and checks the answer.
   *
   * @param method the method on both sides
   * @param body the request body
   * @param requestSchema the body's schema
   * @param path the route below {@code /exchange/v1}
   * @param responseSchema the answer's schema
   * @param success the status a usable answer reaches the client with
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @param idempotencyKey the client's key to relay, or {@code null} to relay none
   * @return the answer or a problem
   */
  @NotNull
  private ResponseEntity<?> checkedBody(
      @NotNull HttpMethod method,
      @NotNull JsonNode body,
      @NotNull String requestSchema,
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull HttpStatus success,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage,
      @Nullable String idempotencyKey) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return failed();
    }
    List<ExchangeSchemas.Violation> violations = schemas.validate(requestSchema, body);
    if (!violations.isEmpty()) {
      return schemaInvalid(violations);
    }
    List<String> unknown = schemas.unknownFields(requestSchema, body);
    ResponseEntity<?> unreportable = unreportable(unknown);
    if (unreportable != null) {
      return unreportable;
    }
    String target = ExchangeController.BACKEND + path;
    return relayed(
        idempotencyKey == null
            ? relay.forward(method, target, body, context, acceptLanguage)
            : relay.forward(method, target, body, context, acceptLanguage, idempotencyKey),
        responseSchema,
        unknown,
        success,
        context,
        request);
  }

  /**
   * Refuses a body whose undeclared field could not be reported as a warning, because its JSON
   * Pointer exceeds {@link ExchangeSchemas#MAX_POINTER} characters; checked before the relay, so a
   * write the backend committed always gets an answer that matches its schema.
   *
   * @param unknown the request's undeclared fields
   * @return {@code 400 SCHEMA_INVALID} naming the fields' parents, or {@code null} when every field
   *     can be reported
   */
  @Nullable
  ResponseEntity<?> unreportable(@NotNull List<String> unknown) {
    List<ExchangeSchemas.Violation> violations =
        unknown.stream()
            .filter(pointer -> pointer.length() > ExchangeSchemas.MAX_POINTER)
            .map(pointer ->
                new ExchangeSchemas.Violation(
                    ExchangeSchemas.reportable(pointer), "holds a property name too long"))
            .distinct()
            .toList();
    return violations.isEmpty() ? null : schemaInvalid(violations);
  }

  /**
   * Reads a page size within a route's contract.
   *
   * @param limit the raw value
   * @param maxLimit the route's largest page size
   * @return the page size, or {@code null} unless the value is an integer from 1 to {@code
   *     maxLimit}
   */
  private static @Nullable Integer pageSize(@NotNull String limit, int maxLimit) {
    if (!LIMIT.matcher(limit).matches()) {
      return null;
    }
    int value = Integer.parseInt(limit);
    return value >= 1 && value <= maxLimit ? value : null;
  }

  /**
   * Turns a relay result into the answer: a usable one gains the request's unknown-field warnings
   * and reaches the client only when it holds its contract.
   *
   * @param result the relay result
   * @param responseSchema the answer's schema
   * @param unknown the request's undeclared fields
   * @param context what the gate established
   * @param request the admitted request
   * @return the answer or a problem
   */
  @NotNull
  ResponseEntity<?> relayed(
      @NotNull ExchangeRelay.Result result,
      @NotNull String responseSchema,
      @NotNull List<String> unknown,
      @NotNull ExchangeRequestContext context,
      @NotNull HttpServletRequest request) {
    return relayed(result, responseSchema, unknown, HttpStatus.OK, context, request);
  }

  /**
   * Turns a relay result into the answer with the given success status.
   *
   * @param result the relay result
   * @param responseSchema the answer's schema
   * @param unknown the request's undeclared fields
   * @param success the status a usable answer reaches the client with
   * @param context what the gate established
   * @param request the admitted request
   * @return the answer or a problem
   */
  @NotNull
  private ResponseEntity<?> relayed(
      @NotNull ExchangeRelay.Result result,
      @NotNull String responseSchema,
      @NotNull List<String> unknown,
      @NotNull HttpStatus success,
      @NotNull ExchangeRequestContext context,
      @NotNull HttpServletRequest request) {
    if (!result.isOk()) {
      return refusal(result);
    }
    JsonNode body = result.body();
    answers.addUnknownFieldWarnings(body, responseSchema, unknown);
    return answers.passesRelayed(body, responseSchema, request, context)
        ? ResponseEntity.status(success).contentType(MediaType.APPLICATION_JSON).body(body)
        : failed();
  }

  /**
   * Relays a {@code POST} without a body.
   *
   * @param path the backend path below the exchange prefix
   * @param responseSchema the answer's schema
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the answer or a problem
   */
  @NotNull
  ResponseEntity<?> command(
      @NotNull String path,
      @NotNull String responseSchema,
      @NotNull HttpServletRequest request,
      @Nullable String acceptLanguage) {
    ExchangeRequestContext context = ExchangeRequestContext.of(request);
    if (context == null) {
      return failed();
    }
    return relayed(
        relay.forward(
            HttpMethod.POST, ExchangeController.BACKEND + path, null, context, acceptLanguage),
        responseSchema,
        List.of(),
        context,
        request);
  }

  /**
   * Answers with a JSON document.
   *
   * @param body the document
   * @return {@code 200}
   */
  static @NotNull ResponseEntity<?> ok(@NotNull JsonNode body) {
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body);
  }

  /**
   * Answers a request body that breaks its schema; every pointer is shortened to one the problem
   * schema can carry.
   *
   * @param violations the violations
   * @return {@code 400 SCHEMA_INVALID} with {@code errors[]}
   */
  @NotNull
  ResponseEntity<?> schemaInvalid(@NotNull List<ExchangeSchemas.Violation> violations) {
    ProblemDetail problem =
        Problems.of(
            loggingProperties,
            HttpStatus.BAD_REQUEST,
            "Bad request",
            "SCHEMA_INVALID",
            "The body does not match the v1 schema.");
    problem.setProperty(
        "errors",
        violations.stream()
            .map(v -> new Problems.FieldError(ExchangeSchemas.reportable(v.pointer()), v.message()))
            .toList());
    return ResponseEntity.badRequest()
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem);
  }

  /**
   * Answers a relay failure.
   *
   * @return {@code 502 BACKEND_RELAY_FAILED}
   */
  @NotNull
  ResponseEntity<?> failed() {
    ExchangeRelay.Result failed = ExchangeRelay.Result.failed();
    return problem(failed.status(), failed.code(), failed.detail());
  }

  /**
   * Builds a problem answer, with the {@code Retry-After} the gateway's gate sends for a relayed
   * gate code that carries one, and the seconds until the next UTC day for a refusal that waits for
   * it.
   *
   * @param status the status
   * @param code the code
   * @param detail the detail
   * @return the answer
   */
  @NotNull
  ResponseEntity<?> problem(int status, @Nullable String code, @Nullable String detail) {
    return problem(status, code, detail, RefusalHints.NONE);
  }

  @NotNull
  private ResponseEntity<?> problem(
      int status, @Nullable String code, @Nullable String detail, @NotNull RefusalHints hints) {
    HttpStatus httpStatus = HttpStatus.valueOf(status);
    ProblemDetail problem =
        Problems.of(
            loggingProperties,
            httpStatus,
            httpStatus.getReasonPhrase(),
            code == null ? ExchangeRelay.RELAY_FAILED : code,
            detail);
    ResponseEntity.BodyBuilder answer =
        ResponseEntity.status(httpStatus).contentType(MediaType.APPLICATION_PROBLEM_JSON);
    String retryAfter = ExchangeRelay.retryAfterSeconds(code, quotas::secondsUntilTomorrow);
    if (retryAfter == null) {
      retryAfter = hints.retryAfter();
    }
    if (retryAfter != null) {
      answer.header(HttpHeaders.RETRY_AFTER, retryAfter);
    }
    if (hints.pointer() != null) {
      problem.setProperty(
          "errors", List.of(new Problems.FieldError(hints.pointer(), "names no known row")));
    }
    if (!hints.starSystems().isEmpty()) {
      problem.setProperty("starSystems", hints.starSystems());
    }
    return answer.body(problem);
  }

  /**
   * Answers a relayed refusal with its hints.
   *
   * @param result the refusal
   * @return the problem
   */
  @NotNull
  private ResponseEntity<?> refusal(@NotNull ExchangeRelay.Result result) {
    return problem(result.status(), result.code(), result.detail(), result.hints());
  }

  /**
   * Answers that a daily limit is exhausted until the next UTC day.
   *
   * @param detail the detail
   * @return {@code 429 QUOTA_EXCEEDED} with {@code Retry-After} up to the next UTC day
   */
  @NotNull
  ResponseEntity<?> quotaExceeded(@NotNull String detail) {
    ProblemDetail problem =
        Problems.of(
            loggingProperties,
            HttpStatus.TOO_MANY_REQUESTS,
            "Refused",
            ExchangeRefusals.QUOTA_EXCEEDED,
            detail);
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, String.valueOf(quotas.secondsUntilTomorrow()))
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem);
  }

  /**
   * Answers that the request lacks the capability its route needs, as the registry gate does.
   *
   * @return {@code 403 SCOPE_MISSING}
   */
  @NotNull
  ResponseEntity<?> scopeMissing() {
    ProblemDetail problem =
        Problems.of(
            loggingProperties,
            HttpStatus.FORBIDDEN,
            "Refused",
            ExchangeRefusals.SCOPE_MISSING,
            ExchangeGateFilter.SCOPE_MISSING_DETAIL);
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem);
  }

  /**
   * Answers that a store the exchange needs is full or unreachable.
   *
   * @param code the code
   * @param detail the detail
   * @param retryAfterSeconds the {@code Retry-After}
   * @return {@code 503} with {@code Retry-After}
   */
  @NotNull
  ResponseEntity<?> unavailable(
      @NotNull String code, @NotNull String detail, long retryAfterSeconds) {
    return refused(HttpStatus.SERVICE_UNAVAILABLE, code, detail, retryAfterSeconds);
  }

  /**
   * Answers a refusal the caller may retry after a known wait.
   *
   * @param status the status
   * @param code the code
   * @param detail the detail
   * @param retryAfterSeconds the {@code Retry-After}
   * @return the problem with {@code Retry-After}
   */
  @NotNull
  ResponseEntity<?> refused(
      @NotNull HttpStatus status,
      @NotNull String code,
      @NotNull String detail,
      long retryAfterSeconds) {
    ProblemDetail problem =
        Problems.of(loggingProperties, status, status.getReasonPhrase(), code, detail);
    return ResponseEntity.status(status)
        .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds))
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem);
  }
}
