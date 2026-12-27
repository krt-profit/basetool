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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.bank.api.BankConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.AppProblemProperties;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import de.greluc.krt.profit.basetool.backend.kernel.EntityInUseException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.ProblemResponseFactory;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.MethodParameter;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Covers the most important RFC7807 error responses produced by {@link GlobalExceptionHandler}:
 * every handler must return {@code application/problem+json} and carry the stable {@code code} /
 * {@code correlationId} extension fields so that the frontend can map the problem to a localized
 * message.
 */
class GlobalExceptionHandlerTest {

  private GlobalExceptionHandler handler;
  private HttpServletRequest request;
  private final MeterRegistry meterRegistry = new SimpleMeterRegistry();

  @BeforeEach
  void setUp() {
    AppProblemProperties props = new AppProblemProperties("https://profit-base.online/problems/");
    ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
    messageSource.setBasename("messages");
    messageSource.setDefaultEncoding("UTF-8");
    messageSource.setFallbackToSystemLocale(false);
    LocaleContextHolder.setLocale(Locale.ENGLISH);
    handler =
        new GlobalExceptionHandler(
            props, new ProblemResponseFactory(props), messageSource, meterRegistry);
    request = mock(HttpServletRequest.class);
    when(request.getRequestURI()).thenReturn("/api/v1/test");
  }

  @AfterEach
  void tearDown() {
    LocaleContextHolder.resetLocaleContext();
  }

  private static void assertCommon(
      ResponseEntity<ProblemDetail> response, HttpStatus expectedStatus, String expectedCode) {
    assertEquals(expectedStatus.value(), response.getStatusCode().value());
    assertEquals(MediaType.APPLICATION_PROBLEM_JSON, response.getHeaders().getContentType());
    ProblemDetail pd = response.getBody();
    assertNotNull(pd);
    assertEquals(expectedStatus.value(), pd.getStatus());
    assertNotNull(pd.getType());
    assertNotNull(pd.getInstance());
    assertNotNull(pd.getProperties());
    assertEquals(expectedCode, pd.getProperties().get("code"));
    assertNotNull(pd.getProperties().get("correlationId"));
    assertTrue(((String) pd.getProperties().get("correlationId")).length() > 0);
  }

  /**
   * Asserts the handler incremented {@code basetool_http_error_total} exactly once for the given
   * stable code (each JUnit test instance owns a fresh registry, so the expected count is 1).
   *
   * @param code the stable {@code CODE_*} error code the increment is tagged with
   */
  private void assertHttpErrorCounted(String code) {
    assertEquals(
        1.0d,
        meterRegistry.get(MetricNames.HTTP_ERROR).tag(MetricNames.TAG_CODE, code).counter().count(),
        "one basetool_http_error_total increment expected for code " + code);
  }

  @Test
  void handleOptimisticLocking_springVariant_returns409WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleOptimisticLockingFailure(
            new ObjectOptimisticLockingFailureException("Mission", "id"), request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_OPTIMISTIC_LOCK);
    assertEquals("Concurrency conflict", resp.getBody().getTitle());
    assertHttpErrorCounted(GlobalExceptionHandler.CODE_OPTIMISTIC_LOCK);
  }

  /**
   * The 409 WARN line must name the conflicting entity, its identifier and the compared version
   * pair. Without the pair, "repeated 409 with nobody else editing" (a fragment that fails to
   * re-echo the bumped version, REQ-FE-003) is indistinguishable from real contention. Stays at
   * WARN — a 409 only fires on an actual conflict, so it is not a flood vector.
   */
  @Test
  void handleOptimisticLocking_logsEntityIdentifierAndVersionPairAtWarn() {
    when(request.getMethod()).thenReturn("PUT");
    when(request.getRequestURI()).thenReturn("/api/v1/orders/42");

    Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      handler.handleOptimisticLockingFailure(
          new ObjectOptimisticLockingFailureException(
              String.class, "00000000-0000-0000-0000-0000000000ab", "expected=4 persisted=9", null),
          request);

      ILoggingEvent warn =
          appender.list.stream()
              .filter(e -> e.getLevel() == Level.WARN)
              .findFirst()
              .orElseThrow(() -> new AssertionError("expected a WARN log line for the 409"));
      String formatted = warn.getFormattedMessage();
      assertTrue(formatted.contains("entity=java.lang.String"), formatted);
      assertTrue(
          formatted.contains("entityId=00000000-0000-0000-0000-0000000000ab"),
          "the conflicting row must be identifiable: " + formatted);
      assertTrue(
          formatted.contains("versions=expected=4 persisted=9"),
          "the compared version pair is what separates contention from a stale echo: " + formatted);
    } finally {
      logger.detachAppender(appender);
    }
  }

  /**
   * A conflict that did not come from the {@code support.OptimisticLock} helpers (the JPA spec
   * exception, raised by Hibernate on flush) carries no entity/identifier, so the context map must
   * degrade to the exception name alone rather than blowing up on a missing accessor.
   */
  @Test
  void handleOptimisticLocking_jpaVariant_logsOnlyTheExceptionName() {
    when(request.getMethod()).thenReturn("PUT");

    Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      handler.handleOptimisticLockingFailure(new OptimisticLockException("stale"), request);

      ILoggingEvent warn =
          appender.list.stream()
              .filter(e -> e.getLevel() == Level.WARN)
              .findFirst()
              .orElseThrow(() -> new AssertionError("expected a WARN log line for the 409"));
      String formatted = warn.getFormattedMessage();
      assertTrue(formatted.contains("exception=OptimisticLockException"), formatted);
      assertFalse(formatted.contains("versions="), "no version pair to report here: " + formatted);
    } finally {
      logger.detachAppender(appender);
    }
  }

  @Test
  void handleOptimisticLocking_jpaVariant_returns409WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleOptimisticLockingFailure(new OptimisticLockException("stale"), request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_OPTIMISTIC_LOCK);
  }

  @Test
  void handlePessimisticLocking_returns409WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handlePessimisticLocking(new PessimisticLockingFailureException("busy"), request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_PESSIMISTIC_LOCK);
    assertEquals("Resource busy", resp.getBody().getTitle());
    assertEquals(
        "This entry is being changed elsewhere right now. Please try again in a moment.",
        resp.getBody().getDetail());
  }

  @Test
  void handlePessimisticLocking_jpaVariant_returns409AndIsCountedFromZero() {
    Counter counted =
        meterRegistry
            .get(MetricNames.HTTP_ERROR)
            .tag(MetricNames.TAG_CODE, GlobalExceptionHandler.CODE_PESSIMISTIC_LOCK)
            .counter();
    assertEquals(0.0d, counted.count(), "the series exists before the first conflict");

    ResponseEntity<ProblemDetail> resp =
        handler.handlePessimisticLocking(new LockTimeoutException("busy"), request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_PESSIMISTIC_LOCK);
    assertHttpErrorCounted(GlobalExceptionHandler.CODE_PESSIMISTIC_LOCK);
  }

  @Test
  void aWriteTheQueryTimeoutEnded_isAnsweredLikeALostLock_andAReadAsAnUnexpectedError() {
    QueryTimeoutException timeout = new QueryTimeoutException("canceling statement");
    MockHttpServletRequest write = new MockHttpServletRequest("POST", "/api/v1/test");
    MockHttpServletRequest read = new MockHttpServletRequest("GET", "/api/v1/test");

    assertCommon(
        handler.handleQueryTimeout(timeout, write),
        HttpStatus.CONFLICT,
        GlobalExceptionHandler.CODE_PESSIMISTIC_LOCK);
    assertCommon(
        handler.handleQueryTimeout(timeout, read),
        HttpStatus.INTERNAL_SERVER_ERROR,
        GlobalExceptionHandler.CODE_INTERNAL_ERROR);
  }

  @Test
  void aWriteTheQueryTimeoutEnded_isCountedApartFromALostLock_andWarned() {
    Counter timeouts =
        meterRegistry
            .get(MetricNames.HTTP_ERROR)
            .tag(MetricNames.TAG_CODE, "QUERY_TIMEOUT")
            .counter();
    assertEquals(0.0d, timeouts.count(), "the series exists before the first timeout");
    Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      handler.handleQueryTimeout(
          new QueryTimeoutException("canceling statement"),
          new MockHttpServletRequest("POST", "/api/v1/test"));
    } finally {
      logger.detachAppender(appender);
    }

    assertEquals(1.0d, timeouts.count());
    assertEquals(
        0.0d,
        meterRegistry
            .get(MetricNames.HTTP_ERROR)
            .tag(MetricNames.TAG_CODE, GlobalExceptionHandler.CODE_PESSIMISTIC_LOCK)
            .counter()
            .count());
    assertTrue(
        appender.list.stream()
            .anyMatch(line ->
                line.getLevel() == Level.WARN
                    && line.getFormattedMessage()
                        .startsWith("A write ran into the query timeout for POST")));
  }

  @Test
  void handleAuthentication_returns401WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAuthentication(new BadCredentialsException("bad creds"), request);

    assertCommon(resp, HttpStatus.UNAUTHORIZED, GlobalExceptionHandler.CODE_UNAUTHENTICATED);
    assertHttpErrorCounted(GlobalExceptionHandler.CODE_UNAUTHENTICATED);
  }

  /**
   * REQ-OBS-001: a 401 UNAUTHENTICATED is the expected default for any unauthenticated caller
   * (internal-TLS health probes hitting {@code /}, bots, pre-login navigation), so it must log at
   * DEBUG — never WARN — to keep the log free of steady probe noise. The counter (asserted above)
   * preserves the signal.
   */
  @Test
  void handleAuthentication_logsAtDebugNotWarn() {
    when(request.getMethod()).thenReturn("GET");
    when(request.getRequestURI()).thenReturn("/");

    Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    Level original = logger.getLevel();
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    logger.setLevel(Level.DEBUG);
    try {
      handler.handleAuthentication(new BadCredentialsException("bad creds"), request);

      assertTrue(
          appender.list.stream().noneMatch(e -> e.getLevel() == Level.WARN),
          "a 401 must not be logged at WARN (unauthenticated is the expected default → probe"
              + " noise)");
      ILoggingEvent debug =
          appender.list.stream()
              .filter(e -> e.getLevel() == Level.DEBUG)
              .filter(e -> e.getFormattedMessage().contains("Authentication required"))
              .findFirst()
              .orElseThrow(() -> new AssertionError("expected a DEBUG log line for the 401"));
      String formatted = debug.getFormattedMessage();
      assertTrue(formatted.contains("GET"), "log must include the HTTP method");
      assertTrue(
          formatted.contains("correlationId="), "log must include the correlationId for tracing");
    } finally {
      logger.setLevel(original);
      logger.detachAppender(appender);
    }
  }

  @Test
  void handleAccessDenied_legacyException_returns403WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAccessDenied(new AccessDeniedException("Access is denied"), request);

    assertCommon(resp, HttpStatus.FORBIDDEN, GlobalExceptionHandler.CODE_ACCESS_DENIED);
    assertHttpErrorCounted(GlobalExceptionHandler.CODE_ACCESS_DENIED);
  }

  @Test
  void handleAccessDenied_authorizationDeniedException_returns403WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAccessDenied(
            new AuthorizationDeniedException(
                "Access denied",
                new AuthorizationResult() {
                  @Override
                  public boolean isGranted() {
                    return false;
                  }
                }),
            request);

    assertCommon(resp, HttpStatus.FORBIDDEN, GlobalExceptionHandler.CODE_ACCESS_DENIED);
  }

  @Test
  void handleAccessDenied_fallsBackToGenericDetailIfBlank() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAccessDenied(new AccessDeniedException(""), request);

    assertEquals("You are not authorized to perform this action.", resp.getBody().getDetail());
  }

  @Test
  void handleValidationExceptions_returns400WithFieldErrors() throws NoSuchMethodException {
    BindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "target");
    bindingResult.addError(new FieldError("target", "name", "must not be blank"));
    MethodArgumentNotValidException ex =
        new MethodArgumentNotValidException(anyMethodParameter(), bindingResult);

    ResponseEntity<ProblemDetail> resp = handler.handleValidationExceptions(ex, request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_VALIDATION_FAILED);
    @SuppressWarnings("unchecked")
    Map<String, String> errors = (Map<String, String>) resp.getBody().getProperties().get("errors");
    assertEquals("must not be blank", errors.get("name"));
    @SuppressWarnings("unchecked")
    List<Map<String, String>> fieldErrors =
        (List<Map<String, String>>) resp.getBody().getProperties().get("fieldErrors");
    assertEquals(1, fieldErrors.size());
    assertEquals("name", fieldErrors.get(0).get("field"));
  }

  /**
   * Returns a method parameter to carry a {@link MethodArgumentNotValidException}; the handler
   * reads only the exception's binding result, so any parameter serves.
   *
   * @return the first parameter of {@link String#valueOf(Object)}
   * @throws NoSuchMethodException never, the method is part of the JDK
   */
  private static MethodParameter anyMethodParameter() throws NoSuchMethodException {
    return new MethodParameter(String.class.getMethod("valueOf", Object.class), 0);
  }

  @Test
  void handleValidationExceptions_logsWarn_withMethodUriAndFieldErrors_butWithoutRejectedValue()
      throws NoSuchMethodException {
    BindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "handover");
    bindingResult.addError(
        new FieldError(
            "handover",
            "recipientHandle",
            "secret-pii-handle",
            false,
            new String[] {"NotBlank"},
            null,
            "must not be blank"));
    MethodArgumentNotValidException ex =
        new MethodArgumentNotValidException(anyMethodParameter(), bindingResult);

    when(request.getMethod()).thenReturn("POST");
    when(request.getRequestURI()).thenReturn("/api/v1/orders/abc/handovers");

    Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      handler.handleValidationExceptions(ex, request);

      ILoggingEvent warn =
          appender.list.stream()
              .filter(e -> e.getLevel() == Level.WARN)
              .filter(e -> e.getFormattedMessage().contains("Validation failed"))
              .findFirst()
              .orElseThrow(() -> new AssertionError("expected WARN log for validation failure"));

      String formatted = warn.getFormattedMessage();
      assertTrue(formatted.contains("POST"), "log must include HTTP method");
      assertTrue(
          formatted.contains("/api/v1/orders/abc/handovers"), "log must include the request URI");
      assertTrue(
          formatted.contains("recipientHandle"), "log must include the offending field name");
      assertTrue(
          formatted.contains("must not be blank"), "log must include the constraint message");
      assertTrue(
          formatted.contains("correlationId="),
          "log must include the correlationId for cross-referencing");
      assertFalse(
          formatted.contains("secret-pii-handle"),
          "log must NOT leak the rejected user-provided value (PII)");
    } finally {
      logger.detachAppender(appender);
    }
  }

  @Test
  void handleConstraintViolation_returns400WithFieldErrors() {
    ConstraintViolation<?> violation = mock(ConstraintViolation.class);
    Path path = mock(Path.class);
    when(path.toString()).thenReturn("page");
    when(violation.getPropertyPath()).thenReturn(path);
    when(violation.getMessage()).thenReturn("must be >= 0");
    ConstraintViolationException ex = new ConstraintViolationException("bad", Set.of(violation));

    ResponseEntity<ProblemDetail> resp = handler.handleConstraintViolation(ex, request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_CONSTRAINT_VIOLATION);
    @SuppressWarnings("unchecked")
    List<Map<String, String>> fieldErrors =
        (List<Map<String, String>>) resp.getBody().getProperties().get("fieldErrors");
    assertEquals(1, fieldErrors.size());
    assertEquals("page", fieldErrors.get(0).get("field"));
    assertEquals("must be >= 0", fieldErrors.get(0).get("message"));
  }

  @Test
  void handleTypeMismatch_returns400WithCode() {
    MethodArgumentTypeMismatchException ex =
        new MethodArgumentTypeMismatchException(
            "abc", Integer.class, "page", null, new IllegalArgumentException("nope"));

    ResponseEntity<ProblemDetail> resp = handler.handleTypeMismatch(ex, request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_TYPE_MISMATCH);
    assertTrue(resp.getBody().getDetail().contains("page"));
  }

  @Test
  void handleMethodNotSupported_returns405WithCode() {
    HttpRequestMethodNotSupportedException ex = new HttpRequestMethodNotSupportedException("PUT");

    ResponseEntity<ProblemDetail> resp = handler.handleMethodNotSupported(ex, request);

    assertCommon(
        resp, HttpStatus.METHOD_NOT_ALLOWED, GlobalExceptionHandler.CODE_METHOD_NOT_ALLOWED);
    assertTrue(resp.getBody().getDetail().contains("PUT"));
  }

  @Test
  void handleNotFound_entityNotFoundException_returns404WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleNotFound(new EntityNotFoundException("Mission 42"), request);

    assertCommon(resp, HttpStatus.NOT_FOUND, GlobalExceptionHandler.CODE_NOT_FOUND);
  }

  @Test
  void handleNotFound_noSuchElement_returns404WithCode() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleNotFound(new NoSuchElementException("gone"), request);

    assertCommon(resp, HttpStatus.NOT_FOUND, GlobalExceptionHandler.CODE_NOT_FOUND);
  }

  @Test
  void handleBadRequest_passesLiteralEnglishMessageThrough() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAppException(
            new BadRequestException("Some literal message that is not a key"), request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_BAD_REQUEST);
    assertEquals("Some literal message that is not a key", resp.getBody().getDetail());
  }

  @Test
  void handleBadRequest_resolvesI18nKeyToEnglish() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAppException(
            new BadRequestException("error.refinery_order.location_required"), request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_BAD_REQUEST);
    assertEquals("A refinery order requires a location.", resp.getBody().getDetail());
  }

  @Test
  void handleBadRequest_resolvesI18nKeyToGermanWhenLocaleIsGerman() {
    LocaleContextHolder.setLocale(Locale.GERMAN);
    ResponseEntity<ProblemDetail> resp =
        handler.handleAppException(
            new BadRequestException("error.refinery_order.location_required"), request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_BAD_REQUEST);
    assertEquals(
        "Für einen Raffinerieauftrag muss ein Lagerort angegeben werden.",
        resp.getBody().getDetail());
  }

  @Test
  void handleBadRequest_resolvesTheAllocationDuplicateKeysInBothLocales() {
    assertEquals(
        "This job order is already allocated on this stock entry.",
        handler
            .handleAppException(
                new BadRequestException("error.inventory.allocation.duplicate.jobOrder"), request)
            .getBody()
            .getDetail());
    assertEquals(
        "This mission is already allocated on this stock entry.",
        handler
            .handleAppException(
                new BadRequestException("error.inventory.allocation.duplicate.mission"), request)
            .getBody()
            .getDetail());

    LocaleContextHolder.setLocale(Locale.GERMAN);
    assertEquals(
        "Dieser Auftrag ist diesem Lagereintrag bereits zugeordnet.",
        handler
            .handleAppException(
                new BadRequestException("error.inventory.allocation.duplicate.jobOrder"), request)
            .getBody()
            .getDetail());
    assertEquals(
        "Dieser Einsatz ist diesem Lagereintrag bereits zugeordnet.",
        handler
            .handleAppException(
                new BadRequestException("error.inventory.allocation.duplicate.mission"), request)
            .getBody()
            .getDetail());
  }

  @Test
  void handleBadRequest_blankMessageFallsBackToGenericLocalized() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAppException(new BadRequestException(""), request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_BAD_REQUEST);
    assertEquals(
        "The request could not be processed because it contains invalid data.",
        resp.getBody().getDetail());
  }

  @Test
  void handleNotFound_resolvesI18nKeyToEnglish() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleNotFound(new NotFoundException("error.user.not_found"), request);

    assertCommon(resp, HttpStatus.NOT_FOUND, GlobalExceptionHandler.CODE_NOT_FOUND);
    assertEquals("User not found.", resp.getBody().getDetail());
  }

  @Test
  void handleNotFound_passesLiteralEnglishMessageThrough() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleNotFound(new NotFoundException("Mission 42 not found"), request);

    assertCommon(resp, HttpStatus.NOT_FOUND, GlobalExceptionHandler.CODE_NOT_FOUND);
    assertEquals("Mission 42 not found", resp.getBody().getDetail());
  }

  @Test
  void handleDuplicateEntity_resolvesI18nKey() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAppException(new DuplicateEntityException("error.user.not_found"), request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_DUPLICATE_ENTITY);
    assertEquals("User not found.", resp.getBody().getDetail());
  }

  @Test
  void handleAllExceptions_returns500WithCorrelationIdAndGenericDetail() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleAllExceptions(new RuntimeException("secret internal detail"), request);

    assertCommon(
        resp, HttpStatus.INTERNAL_SERVER_ERROR, GlobalExceptionHandler.CODE_INTERNAL_ERROR);
    String detail = resp.getBody().getDetail();
    assertNotNull(detail);
    assertTrue(
        !detail.contains("secret internal detail"),
        "internal exception message must not leak to client");
  }

  /**
   * APPSEC-06: a raw {@link IllegalStateException} is a server defect — the JDK, Spring and
   * Hibernate throw it for states that should not exist, with messages that can carry data values.
   * It must therefore be a 500 with the generic detail, never a 400 echoing its message.
   */
  @Test
  void handleIllegalState_returns500AndNeverEchoesTheMessage() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleIllegalState(
            new IllegalStateException("Duplicate key member-42@example.invalid"), request);

    assertCommon(
        resp, HttpStatus.INTERNAL_SERVER_ERROR, GlobalExceptionHandler.CODE_INTERNAL_ERROR);
    String detail = resp.getBody().getDetail();
    assertNotNull(detail);
    assertTrue(
        !detail.contains("member-42"),
        "an IllegalStateException message must not reach the client");
    assertNotNull(
        resp.getBody().getProperties().get("correlationId"),
        "the 500 carries the correlation id that ties it to the logged stack trace");
  }

  /**
   * Client-side guards throw {@link BadRequestException} with i18n keys that resolve in both
   * locales.
   */
  @Test
  void handleBadRequest_resolvesTheFormerIllegalStateGuardKeysInBothLocales() {
    assertEquals(
        "This stock entry is not (or no longer) allocated to this job order. Please reload the"
            + " page.",
        handler
            .handleAppException(
                new BadRequestException("error.job_order.inventory_item_not_linked"), request)
            .getBody()
            .getDetail());
    assertEquals(
        "The refinery order is already completed and stored.",
        handler
            .handleAppException(
                new BadRequestException("error.refinery_order.already_stored"), request)
            .getBody()
            .getDetail());
    assertEquals(
        "The account still exists in Keycloak and therefore cannot be deleted.",
        handler
            .handleAppException(new BadRequestException("error.user.still_in_keycloak"), request)
            .getBody()
            .getDetail());

    LocaleContextHolder.setLocale(Locale.GERMAN);
    assertEquals(
        "Der Lagereintrag ist diesem Auftrag nicht (mehr) zugeordnet. Bitte lade die Seite neu.",
        handler
            .handleAppException(
                new BadRequestException("error.job_order.inventory_item_not_linked"), request)
            .getBody()
            .getDetail());
    assertEquals(
        "Der Raffinerieauftrag ist bereits abgeschlossen und eingelagert.",
        handler
            .handleAppException(
                new BadRequestException("error.refinery_order.already_stored"), request)
            .getBody()
            .getDetail());
    assertEquals(
        "Das Konto existiert noch in Keycloak und kann deshalb nicht gelöscht werden.",
        handler
            .handleAppException(new BadRequestException("error.user.still_in_keycloak"), request)
            .getBody()
            .getDetail());
  }

  @Test
  void handleEntityInUse_messageIsPassedThroughWhenPresent() {
    EntityInUseException ex =
        new de.greluc.krt.profit.basetool.backend.kernel.EntityInUseException(
            "Mission is referenced by 3 inventory items");
    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, ex.code());
    assertEquals("Mission is referenced by 3 inventory items", resp.getBody().getDetail());
  }

  @Test
  void handleEntityInUse_fallsBackToLocalizedDetailWhenMessageBlank() {
    EntityInUseException ex =
        new de.greluc.krt.profit.basetool.backend.kernel.EntityInUseException("");
    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, ex.code());
    assertEquals(
        "The entry cannot be deleted because it is still in use.", resp.getBody().getDetail());
  }

  @Test
  void handleBusinessConflict_messageIsPassedThroughWhenPresent() {
    BusinessConflictException ex =
        new de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException(
            "Mission already completed");
    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, ex.code());
    assertEquals("Mission already completed", resp.getBody().getDetail());
  }

  @Test
  void handleBusinessConflict_fallsBackToLocalizedDetailWhenMessageBlank() {
    BusinessConflictException ex =
        new de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException(null);
    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, ex.code());
    assertNotNull(resp.getBody().getDetail());
  }

  @Test
  void handleResponseStatus_400_mapsToBadRequestCode() {
    org.springframework.web.server.ResponseStatusException ex =
        new org.springframework.web.server.ResponseStatusException(
            HttpStatus.BAD_REQUEST, "missing field");

    ResponseEntity<ProblemDetail> resp = handler.handleResponseStatus(ex, request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_BAD_REQUEST);
    assertEquals("missing field", resp.getBody().getTitle());
  }

  @Test
  void handleResponseStatus_401_mapsToUnauthenticatedCode() {
    org.springframework.web.server.ResponseStatusException ex =
        new org.springframework.web.server.ResponseStatusException(HttpStatus.UNAUTHORIZED, null);

    ResponseEntity<ProblemDetail> resp = handler.handleResponseStatus(ex, request);

    assertCommon(resp, HttpStatus.UNAUTHORIZED, GlobalExceptionHandler.CODE_UNAUTHENTICATED);
    assertEquals(HttpStatus.UNAUTHORIZED.getReasonPhrase(), resp.getBody().getTitle());
  }

  @Test
  void handleResponseStatus_404_mapsToNotFoundCode() {
    org.springframework.web.server.ResponseStatusException ex =
        new org.springframework.web.server.ResponseStatusException(
            HttpStatus.NOT_FOUND, "no such mission");

    ResponseEntity<ProblemDetail> resp = handler.handleResponseStatus(ex, request);

    assertCommon(resp, HttpStatus.NOT_FOUND, GlobalExceptionHandler.CODE_NOT_FOUND);
  }

  @Test
  void handleResponseStatus_409_mapsToDuplicateEntityCode() {
    org.springframework.web.server.ResponseStatusException ex =
        new org.springframework.web.server.ResponseStatusException(
            HttpStatus.CONFLICT, "duplicate");

    ResponseEntity<ProblemDetail> resp = handler.handleResponseStatus(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_DUPLICATE_ENTITY);
  }

  @Test
  void handleResponseStatus_500_mapsToInternalErrorCode() {
    org.springframework.web.server.ResponseStatusException ex =
        new org.springframework.web.server.ResponseStatusException(
            HttpStatus.INTERNAL_SERVER_ERROR, "boom");

    ResponseEntity<ProblemDetail> resp = handler.handleResponseStatus(ex, request);

    assertCommon(
        resp, HttpStatus.INTERNAL_SERVER_ERROR, GlobalExceptionHandler.CODE_INTERNAL_ERROR);
  }

  @Test
  void handleResponseStatus_405_mapsToMethodNotAllowedCode() {
    org.springframework.web.server.ResponseStatusException ex =
        new org.springframework.web.server.ResponseStatusException(
            HttpStatus.METHOD_NOT_ALLOWED, "GET only");

    ResponseEntity<ProblemDetail> resp = handler.handleResponseStatus(ex, request);

    assertCommon(
        resp, HttpStatus.METHOD_NOT_ALLOWED, GlobalExceptionHandler.CODE_METHOD_NOT_ALLOWED);
  }

  @Test
  void handleResponseStatus_403_mapsToAccessDeniedCode() {
    org.springframework.web.server.ResponseStatusException ex =
        new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, null);

    ResponseEntity<ProblemDetail> resp = handler.handleResponseStatus(ex, request);

    assertCommon(resp, HttpStatus.FORBIDDEN, GlobalExceptionHandler.CODE_ACCESS_DENIED);
  }

  @Test
  void handleErrorResponseException_preservesProblemDetailBody() {
    ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "preset detail");
    body.setTitle("Preset Title");

    org.springframework.web.ErrorResponseException ex =
        new org.springframework.web.ErrorResponseException(HttpStatus.BAD_REQUEST, body, null);

    ResponseEntity<ProblemDetail> resp = handler.handleErrorResponseException(ex, request);

    assertEquals(HttpStatus.BAD_REQUEST.value(), resp.getStatusCode().value());
    assertEquals("Preset Title", resp.getBody().getTitle());
    assertEquals("preset detail", resp.getBody().getDetail());
    assertNotNull(resp.getBody().getProperties().get("code"));
    assertNotNull(resp.getBody().getProperties().get("correlationId"));
    assertEquals(request.getRequestURI(), resp.getBody().getInstance().toString());
  }

  @Test
  void handleErrorResponseException_preservesPreExistingCodeAndCorrelationId() {
    ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "x");
    body.setProperty("code", "CUSTOM_CODE");
    body.setProperty("correlationId", "preset-cid");

    org.springframework.web.ErrorResponseException ex =
        new org.springframework.web.ErrorResponseException(HttpStatus.NOT_FOUND, body, null);

    ResponseEntity<ProblemDetail> resp = handler.handleErrorResponseException(ex, request);

    assertEquals(
        "CUSTOM_CODE",
        resp.getBody().getProperties().get("code"),
        "pre-existing code must NOT be overwritten");
    assertEquals(
        "preset-cid",
        resp.getBody().getProperties().get("correlationId"),
        "pre-existing correlationId must NOT be overwritten");
  }

  @Test
  void handleHttpMessageNotReadable_returns400WithGenericDetail() {
    org.springframework.http.converter.HttpMessageNotReadableException ex =
        new org.springframework.http.converter.HttpMessageNotReadableException(
            "broken json with sensitive payload",
            new org.springframework.http.HttpInputMessage() {
              @Override
              public java.io.InputStream getBody() {
                return java.io.InputStream.nullInputStream();
              }

              @Override
              public org.springframework.http.HttpHeaders getHeaders() {
                return new org.springframework.http.HttpHeaders();
              }
            });

    ResponseEntity<ProblemDetail> resp = handler.handleHttpMessageNotReadable(ex, request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, GlobalExceptionHandler.CODE_BAD_REQUEST);
    assertTrue(
        !resp.getBody().getDetail().contains("sensitive payload"),
        "raw exception message must NOT leak through the detail");
  }

  @Test
  void handleDataIntegrityViolation_returns409WithGenericDetail() {
    org.springframework.dao.DataIntegrityViolationException ex =
        new org.springframework.dao.DataIntegrityViolationException(
            "could not execute statement",
            new RuntimeException(
                "ERROR: insert or update violates foreign key constraint \"fk_mission_owner\"\n  "
                    + "Detail: Key (owner_id)=(123) is not present in table \"users\""));

    ResponseEntity<ProblemDetail> resp = handler.handleDataIntegrityViolation(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_DATA_INTEGRITY);
    assertTrue(
        !resp.getBody().getDetail().contains("fk_mission_owner"),
        "constraint name must NOT leak through the detail");
    assertTrue(
        !resp.getBody().getDetail().contains("(owner_id)=(123)"),
        "row data from the cause message must NOT leak through the detail");
  }

  @Test
  void handleDataIntegrityViolation_handlesNullCauseGracefully() {
    org.springframework.dao.DataIntegrityViolationException ex =
        new org.springframework.dao.DataIntegrityViolationException("statement failed");

    ResponseEntity<ProblemDetail> resp = handler.handleDataIntegrityViolation(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, GlobalExceptionHandler.CODE_DATA_INTEGRITY);
  }

  @Test
  void handleExternalService_returns502_andDoesNotLeakUpstreamMessage() {
    de.greluc.krt.profit.basetool.backend.kernel.ExternalServiceException ex =
        new de.greluc.krt.profit.basetool.backend.kernel.ExternalServiceException(
            "Keycloak returned 503: <html><body>realm offline</body></html>");

    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.BAD_GATEWAY, ex.code());
    assertTrue(
        !resp.getBody().getDetail().contains("realm offline"),
        "raw upstream response must NOT leak through the client-visible detail");
    String cid = (String) resp.getBody().getProperties().get("correlationId");
    assertNotNull(cid);
    assertTrue(cid.length() > 0);
  }

  /**
   * An upstream {@link RestClientException}, even a 4xx, maps to 502 without relaying the upstream
   * body (CWE-209).
   */
  @Test
  void handleRestClient_returns502_andDoesNotLeakTheUpstreamBody() {
    org.springframework.web.client.RestClientException ex =
        org.springframework.web.client.HttpClientErrorException.create(
            HttpStatus.FORBIDDEN,
            "Forbidden",
            org.springframework.http.HttpHeaders.EMPTY,
            "{\"error\":\"HTTP 403 Forbidden\",\"realm\":\"basetool\"}"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8),
            java.nio.charset.StandardCharsets.UTF_8);

    ResponseEntity<ProblemDetail> resp = handler.handleRestClientException(ex, request);

    assertCommon(resp, HttpStatus.BAD_GATEWAY, "EXTERNAL_SERVICE_ERROR");
    assertTrue(
        !resp.getBody().getDetail().contains("realm"),
        "the upstream response body must NOT reach the client-visible detail");
    assertNotNull(resp.getBody().getProperties().get("correlationId"));
  }

  /**
   * Spring's own handler resolution dispatches an upstream failure to the {@link
   * RestClientException} handler rather than the {@code Exception} fallback.
   */
  @Test
  void springResolvesAnUpstreamFailureToTheRestClientHandlerNotTheFallback() {
    ExceptionHandlerMethodResolver resolver =
        new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

    assertEquals(
        "handleRestClientException",
        resolver
            .resolveMethod(new org.springframework.web.client.ResourceAccessException("x"))
            .getName());
    assertEquals(
        "handleRestClientException",
        resolver
            .resolveMethod(
                org.springframework.web.client.HttpClientErrorException.create(
                    HttpStatus.FORBIDDEN,
                    "Forbidden",
                    org.springframework.http.HttpHeaders.EMPTY,
                    new byte[0],
                    java.nio.charset.StandardCharsets.UTF_8))
            .getName());
  }

  /** A connection failure takes the same route — there is no status to misread there at all. */
  @Test
  void handleRestClient_mapsAConnectionFailureToo() {
    ResponseEntity<ProblemDetail> resp =
        handler.handleRestClientException(
            new org.springframework.web.client.ResourceAccessException("connect timed out"),
            request);

    assertCommon(resp, HttpStatus.BAD_GATEWAY, "EXTERNAL_SERVICE_ERROR");
    assertTrue(
        !resp.getBody().getDetail().contains("connect timed out"),
        "the transport-level message must NOT reach the client-visible detail");
  }

  /**
   * A rejected request's log line names the source frame that threw the {@code
   * BadRequestException}, never its message (REQ-OBS-004).
   */
  @Test
  void aRefusalNamesTheSourceLineThatProducedIt() {
    de.greluc.krt.profit.basetool.backend.kernel.BadRequestException ex =
        new de.greluc.krt.profit.basetool.backend.kernel.BadRequestException(
            "A user may belong to at most two Staffeln (REQ-ORG-017)");

    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.BAD_REQUEST, "BAD_REQUEST");
    assertTrue(
        resp.getBody().getDetail().contains("at most two Staffeln"),
        "the caller must still be told why");

    java.lang.reflect.Method origin =
        java.util.Arrays.stream(ApplicationProblemHandlers.class.getDeclaredMethods())
            .filter(m -> "originOf".equals(m.getName()))
            .findFirst()
            .orElseThrow();
    origin.setAccessible(true);
    Object frame;
    try {
      frame = origin.invoke(null, ex);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
    assertEquals(
        "GlobalExceptionHandlerTest.java:" + (ex.getStackTrace()[0].getLineNumber()),
        frame,
        "the innermost frame belonging to this application is the one worth logging");
  }

  /**
   * The routing half. Without a dedicated handler this lands on {@code handleAllExceptions}, which
   * is how a client closing an SSE tab became an {@code ERROR} with a stack trace in production —
   * 30 of 50 WARN/ERROR lines in one 16-hour window came from this single cause.
   */
  @Test
  void springResolvesADisconnectedClientToItsOwnHandlerNotTheFallback() {
    ExceptionHandlerMethodResolver resolver =
        new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

    assertEquals(
        "handleDisconnectedClient",
        resolver
            .resolveMethod(
                new org.springframework.web.context.request.async.AsyncRequestNotUsableException(
                    "Servlet container error notification for disconnected client",
                    new java.io.IOException("Broken pipe")))
            .getName());
  }

  /** The disconnected-client handler is {@code void} and writes no response body. */
  @Test
  void aDisconnectedClientHandlerReturnsNothingAtAll() throws Exception {
    assertEquals(
        void.class,
        GlobalExceptionHandler.class
            .getMethod(
                "handleDisconnectedClient",
                org.springframework.web.context.request.async.AsyncRequestNotUsableException.class,
                HttpServletRequest.class)
            .getReturnType(),
        "a body cannot be written to a closed connection, and writing one is what produced the"
            + " HttpMessageNotWritableException warning this handler exists to stop");

    handler.handleDisconnectedClient(
        new org.springframework.web.context.request.async.AsyncRequestNotUsableException(
            "Servlet container error notification for disconnected client",
            new java.io.IOException("Broken pipe")),
        request);
  }

  @Test
  void handleReportGeneration_returns500_andDoesNotLeakLibraryError() {
    de.greluc.krt.profit.basetool.backend.kernel.ReportGenerationException ex =
        new de.greluc.krt.profit.basetool.backend.kernel.ReportGenerationException(
            "openpdf: invalid font /usr/share/fonts/missing.ttf", new RuntimeException());

    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.INTERNAL_SERVER_ERROR, ex.code());
    assertTrue(
        !resp.getBody().getDetail().contains("/usr/share/fonts"),
        "internal file paths must NOT leak through the client-visible detail");
  }

  @Test
  void handleBankConflict_returns409WithBankSpecificCodeAndProperties() {
    BankConflictException ex =
        new BankConflictException(
            BankConflictException.CODE_BANK_OVERDRAFT, "Overdraft", Map.of("available", 100));

    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, BankConflictException.CODE_BANK_OVERDRAFT);
    assertEquals(100, resp.getBody().getProperties().get("available"));
  }

  @Test
  void handleBankConflict_fallsBackToLocalizedDetailWhenMessageBlank() {
    BankConflictException ex =
        new BankConflictException(BankConflictException.CODE_BANK_ACCOUNT_CLOSED, "");

    ResponseEntity<ProblemDetail> resp = handler.handleAppException(ex, request);

    assertCommon(resp, HttpStatus.CONFLICT, BankConflictException.CODE_BANK_ACCOUNT_CLOSED);
    assertEquals("The account is closed and rejects bookings.", resp.getBody().getDetail());
  }
}
