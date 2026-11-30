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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ParsedEntry;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins that a blueprint upload which does not read or bind is refused as unreadable and logged by
 * class, position and property path, while no value of the upload reaches a log line (REQ-INV-014,
 * REQ-OBS-004).
 */
class BlueprintExportParserTest {

  private static final String MARKER = "SECRETMARKER06";

  private static final String UNREADABLE = "error.personalBlueprint.import.unreadable";

  private final JsonMapper mapper = JsonMapper.builder().build();

  private final Logger logger = (Logger) LoggerFactory.getLogger(BlueprintExportParser.class);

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
    MockMultipartFile upload = upload("{\"blueprints\": [" + MARKER + "]}");

    BadRequestException refusal =
        catchThrowableOfType(
            BadRequestException.class, () -> BlueprintExportParser.parse(mapper, upload));

    assertThat(refusal.getMessage()).isEqualTo(UNREADABLE);
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "Blueprint import: unreadable upload (exception=StreamReadException line=1"
                      + " column=17)");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void anEntryOfTheWrongShapeIsRefusedAsUnreadableAndLoggedByItsPath() {
    BadRequestException refusal =
        catchThrowableOfType(
            BadRequestException.class,
            () ->
                BlueprintExportParser.parse(
                    mapper,
                    upload(
                        "{\"blueprints\": [{\"productName\": \"Arclight\", \"ts\": \""
                            + MARKER
                            + "\"}]}")));

    assertThat(refusal.getMessage()).isEqualTo(UNREADABLE);
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .startsWith("Blueprint import: unreadable upload (exception=")
              .endsWith(" path=blueprints[0].ts)");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void anUnparseableReceivedAtCountsAsAbsentAndIsNotLogged() {
    List<ParsedEntry> entries =
        BlueprintExportParser.parse(
            mapper,
            upload("[{\"productName\": \"Arclight\", \"receivedAt\": \"" + MARKER + "\"}]"));

    assertThat(entries)
        .singleElement()
        .satisfies(entry -> assertThat(entry.suggestedAcquiredAt()).isNull());
    assertThat(LogLines.rendered(appender.list))
        .contains("ignoring an unparseable receivedAt")
        .doesNotContain(MARKER);
  }

  private static MockMultipartFile upload(String json) {
    return new MockMultipartFile("file", "blueprints.json", "application/json", json.getBytes());
  }
}
