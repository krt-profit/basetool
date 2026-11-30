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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins that a ship-list upload which does not parse or bind is refused as unparseable and logged by
 * class, position and property path, while no value of the upload reaches a log line (REQ-OBS-004).
 */
class FleetExportParserTest {

  private static final String MARKER = "SECRETMARKER06";

  private static final String UNPARSEABLE =
      "The uploaded file could not be parsed as a valid ship-list JSON.";

  private final JsonMapper mapper = JsonMapper.builder().build();

  private final Logger logger = (Logger) LoggerFactory.getLogger(FleetExportParser.class);

  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  private Level previousLevel;

  @BeforeEach
  void attach() {
    appender.start();
    logger.addAppender(appender);
    previousLevel = logger.getLevel();
    logger.setLevel(Level.DEBUG);
  }

  @AfterEach
  void detach() {
    logger.detachAppender(appender);
    logger.setLevel(previousLevel);
  }

  @Test
  void invalidJsonIsRefusedAndLoggedByPositionWithoutTheToken() {
    BadRequestException refusal =
        catchThrowableOfType(
            BadRequestException.class,
            () -> FleetExportParser.parse(mapper, upload("[{\"name\": " + MARKER + "}]")));

    assertThat(refusal.getMessage()).isEqualTo(UNPARSEABLE);
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "Hangar import: unparseable upload (exception=StreamReadException line=1"
                      + " column=11)");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aRecordOfTheWrongShapeIsRefusedAsUnparseableAndLoggedByItsPath() {
    MockMultipartFile upload =
        upload("[{\"pledge_id\": 1, \"name\": \"Cutter\", \"lti\": \"" + MARKER + "\"}]");

    BadRequestException refusal =
        catchThrowableOfType(
            BadRequestException.class, () -> FleetExportParser.parse(mapper, upload));

    assertThat(refusal.getMessage()).isEqualTo(UNPARSEABLE);
    assertThat(appender.list)
        .singleElement()
        .satisfies(event ->
            assertThat(event.getFormattedMessage())
                .startsWith("Hangar import: unparseable upload (exception=")
                .endsWith(" path=[0].lti)"));
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void anUnreadableUploadIsLoggedByItsClassAlone() throws IOException {
    MultipartFile file = mock(MultipartFile.class);
    when(file.getSize()).thenReturn(1L);
    when(file.getBytes()).thenThrow(new IOException("cannot read " + MARKER));

    BadRequestException refusal =
        catchThrowableOfType(
            BadRequestException.class, () -> FleetExportParser.parse(mapper, file));

    assertThat(refusal.getMessage()).isEqualTo("The uploaded file could not be read.");
    assertThat(appender.list)
        .singleElement()
        .satisfies(event ->
            assertThat(event.getFormattedMessage())
                .isEqualTo("Hangar import: the upload could not be read (exception=IOException)"));
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aWellFormedUploadParsesWithoutALogLine() {
    List<FleetExportParser.FleetImportEntry> entries =
        FleetExportParser.parse(
            mapper, upload("[{\"pledge_id\": 1, \"name\": \"Cutter\", \"lti\": true}]"));

    assertThat(entries).hasSize(1);
    assertThat(appender.list).isEmpty();
  }

  private static MockMultipartFile upload(String json) {
    return new MockMultipartFile("file", "ships.json", "application/json", json.getBytes());
  }
}
