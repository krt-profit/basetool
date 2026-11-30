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

package de.greluc.krt.profit.basetool.testsupport.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pins that {@link LogLines} renders a cause's message as well as the event's own message. */
class LogLinesTest {

  private static final Logger LOGGER = new LoggerContext().getLogger(LogLinesTest.class);

  @Test
  void anEventWithoutAThrowableRendersAsItsFormattedMessage() {
    ILoggingEvent event = event("parsed {} rows", null, 3);

    assertThat(LogLines.rendered(event)).isEqualTo("parsed 3 rows");
  }

  @Test
  void anEventWithAThrowableRendersEveryMessageOfTheChain() {
    IllegalStateException failure =
        new IllegalStateException("outer", new IllegalArgumentException("inner-marker"));

    String rendered = LogLines.rendered(event("relay failed", failure));

    assertThat(rendered)
        .startsWith("relay failed")
        .contains("IllegalStateException: outer")
        .contains("IllegalArgumentException: inner-marker");
  }

  @Test
  void severalEventsRenderOneAfterTheOther() {
    String rendered = LogLines.rendered(List.of(event("first", null), event("second", null)));

    assertThat(rendered).isEqualTo("first" + System.lineSeparator() + "second");
    assertThat(LogLines.rendered(List.of())).isEmpty();
  }

  private static ILoggingEvent event(String format, Throwable thrown, Object... args) {
    return new LoggingEvent(Logger.FQCN, LOGGER, Level.WARN, format, thrown, args);
  }
}
