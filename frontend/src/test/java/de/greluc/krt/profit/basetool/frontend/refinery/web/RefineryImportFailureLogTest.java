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

package de.greluc.krt.profit.basetool.frontend.refinery.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.refinery.client.RefineryBackendClient;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryImportDraftDto;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins how the refinery import logs a failure: an unparseable upload and a Jackson failure of the
 * relay by class and position, never with the extract's text, and any other relay failure at ERROR
 * with its stack trace (REQ-OBS-004).
 */
class RefineryImportFailureLogTest {

  private static final String MARKER = "SECRETMARKER06";

  private static final String IMPORT_PATH = "/api/v1/refinery-orders/import-extract";

  private final BackendApiClient backendApiClient = mock(BackendApiClient.class);

  private final RefineryImportProxyController controller =
      new RefineryImportProxyController(new RefineryBackendClient(backendApiClient));

  private final RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

  private final Logger logger =
      (Logger) LoggerFactory.getLogger(RefineryImportProxyController.class);

  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  @BeforeEach
  void attach() {
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void detach() {
    logger.detachAppender(appender);
  }

  @Test
  void anUnparseableUploadIsLoggedByPositionWithoutTheExtractsText() {
    controller.importExtract(upload("{\"schemaVersion\": " + MARKER + "}"), redirectAttributes);

    assertThat(redirectAttributes.getFlashAttributes().get("importErrorKey"))
        .isEqualTo("refineryImport.error.invalidFile");
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "Refinery import upload was not parseable JSON (exception=StreamReadException"
                      + " line=1 column=19)");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aJacksonFailureOfTheRelayIsLoggedAtWarnWithoutItsMessage() {
    JacksonException parse =
        catchThrowableOfType(
            JacksonException.class,
            () -> JsonMapper.builder().build().readTree("{\"goods\": " + MARKER + "}"));
    when(backendApiClient.post(eq(IMPORT_PATH), any(), eq(RefineryImportDraftDto.class)))
        .thenThrow(parse);

    controller.importExtract(upload("{\"schemaVersion\":1}"), redirectAttributes);

    assertThat(redirectAttributes.getFlashAttributes().get("importErrorKey"))
        .isEqualTo("refineryImport.error.failed");
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "Refinery import relay failed (exception=StreamReadException line=1"
                      + " column=11)");
          assertThat(event.getThrowableProxy()).isNull();
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void anyOtherRelayFailureIsLoggedAtErrorWithItsStackTrace() {
    IllegalStateException failure = new IllegalStateException("boom");
    when(backendApiClient.post(eq(IMPORT_PATH), any(), eq(RefineryImportDraftDto.class)))
        .thenThrow(failure);

    controller.importExtract(upload("{\"schemaVersion\":1}"), redirectAttributes);

    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.ERROR);
          assertThat(event.getFormattedMessage()).isEqualTo("Refinery import relay failed");
          assertThat(event.getThrowableProxy().getClassName())
              .isEqualTo(IllegalStateException.class.getName());
        });
  }

  private static MockMultipartFile upload(String json) {
    return new MockMultipartFile(
        "file", "extract.json", "application/json", json.getBytes(StandardCharsets.UTF_8));
  }
}
