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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins that {@link P4kImportJobMapper} maps an unreadable stored result to no result and logs it by
 * class and property path, never with the stored content (REQ-OBS-004).
 */
class P4kImportJobMapperTest {

  private static final String MARKER = "SECRETMARKER06";

  private final P4kImportJobMapper mapper = new P4kImportJobMapper(JsonMapper.builder().build());

  @Test
  void anUnreadableStoredResultMapsToNoResultAndIsLoggedWithoutItsContent() {
    P4kImportJob job = new P4kImportJob();
    job.setResultJson("{\"dryRun\": \"" + MARKER + "\"}");

    Logger logger = (Logger) LoggerFactory.getLogger(P4kImportJobMapper.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    P4kImportJobDto dto;
    try {
      dto = mapper.toDto(job);
    } finally {
      logger.detachAppender(appender);
    }

    assertThat(dto.result()).isNull();
    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .startsWith("P4K import job: stored result_json could not be parsed (exception=")
              .endsWith(" path=dryRun)");
        });
    assertThat(LogLines.rendered(appender.list)).doesNotContain(MARKER);
  }

  @Test
  void aBlankStoredResultMapsToNoResultWithoutALogLine() {
    P4kImportJob job = new P4kImportJob();
    job.setResultJson("  ");

    assertThat(mapper.toDto(job).result()).isNull();
  }
}
