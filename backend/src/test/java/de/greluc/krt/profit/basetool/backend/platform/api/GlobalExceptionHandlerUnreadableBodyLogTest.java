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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.kernel.AppProblemProperties;
import de.greluc.krt.profit.basetool.backend.kernel.ProblemResponseFactory;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageNotReadableException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins that the unreadable-body 400 logs the parse failure's class, position and property path and
 * never a part of the body, neither through the exception's message nor through its cause
 * (REQ-OBS-004).
 */
class GlobalExceptionHandlerUnreadableBodyLogTest {

  private static final String MARKER = "SECRETMARKER06";

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /**
   * A request body's target shape.
   *
   * @param name the name
   * @param count the count
   */
  record Body(String name, Integer count) {}

  private final Logger logger = (Logger) LoggerFactory.getLogger(ProblemSupport.LOGGER_NAME);

  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  private GlobalExceptionHandler handler;

  private HttpServletRequest request;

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
            props, new ProblemResponseFactory(props), messageSource, new SimpleMeterRegistry());
    request = mock(HttpServletRequest.class);
    when(request.getMethod()).thenReturn("POST");
    when(request.getRequestURI()).thenReturn("/api/v1/test");
    when(request.getContentType()).thenReturn("application/json");
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void tearDown() {
    logger.detachAppender(appender);
    LocaleContextHolder.resetLocaleContext();
  }

  @Test
  void aSyntaxErrorIsLoggedByPositionWithoutTheToken() {
    JacksonException cause =
        catchThrowableOfType(
            JacksonException.class, () -> MAPPER.readTree("{\"name\": " + MARKER + "}"));

    handler.handleHttpMessageNotReadable(unreadable(cause), request);

    assertThat(warnings())
        .singleElement()
        .satisfies(line ->
            assertThat(line)
                .contains("rootCause=StreamReadException")
                .contains(
                    "parseFailure=exception=HttpMessageNotReadableException"
                        + " cause=StreamReadException line=1 column=10"));
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aTypeMismatchIsLoggedByItsPathWithoutTheValue() {
    JacksonException cause =
        catchThrowableOfType(
            JacksonException.class,
            () -> MAPPER.readValue("{\"count\": \"" + MARKER + "\"}", Body.class));

    handler.handleHttpMessageNotReadable(unreadable(cause), request);

    assertThat(warnings())
        .singleElement()
        .satisfies(line ->
            assertThat(line).contains("cause=InvalidFormatException").contains(" path=count"));
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  private List<String> warnings() {
    return appender.list.stream()
        .filter(event -> event.getLevel() == Level.WARN)
        .map(ILoggingEvent::getFormattedMessage)
        .toList();
  }

  private static HttpMessageNotReadableException unreadable(JacksonException cause) {
    return new HttpMessageNotReadableException(
        "JSON parse error: " + cause.getMessage(),
        cause,
        new HttpInputMessage() {
          @Override
          public InputStream getBody() {
            return InputStream.nullInputStream();
          }

          @Override
          public HttpHeaders getHeaders() {
            return new HttpHeaders();
          }
        });
  }
}
