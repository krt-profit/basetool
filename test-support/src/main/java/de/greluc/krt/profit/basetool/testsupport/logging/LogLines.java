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

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/**
 * Renders captured logback events as everything an appender can write from them: the formatted
 * message and the whole throwable chain with each exception's message, so a test can assert that a
 * value reached no log line in any form (REQ-OBS-004).
 */
public final class LogLines {

  /** Non-instantiable holder of the renderers. */
  private LogLines() {}

  /**
   * Renders one event as its formatted message followed by its throwable chain, if it has one.
   *
   * @param event the captured event
   * @return the message and, on following lines, every exception of the chain with its message and
   *     stack
   */
  public static @NotNull String rendered(@NotNull ILoggingEvent event) {
    IThrowableProxy thrown = event.getThrowableProxy();
    if (thrown == null) {
      return event.getFormattedMessage();
    }
    return event.getFormattedMessage()
        + System.lineSeparator()
        + ThrowableProxyUtil.asString(thrown);
  }

  /**
   * Renders every event as {@link #rendered(ILoggingEvent)} does, one after the other.
   *
   * @param events the captured events, in emission order
   * @return the renderings joined by line breaks; empty when no event was captured
   */
  public static @NotNull String rendered(@NotNull List<ILoggingEvent> events) {
    return events.stream()
        .map(LogLines::rendered)
        .collect(Collectors.joining(System.lineSeparator()));
  }
}
