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

package de.greluc.krt.profit.basetool.backend.notification.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationParamsCodec;
import de.greluc.krt.profit.basetool.testsupport.logging.LogLines;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.exc.StreamWriteException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Unit tests for {@link NotificationParamsCodec}: the round trip, the empty cases and a malformed
 * payload, which is logged without any of its content (REQ-OBS-004).
 */
class NotificationParamsCodecTest {

  private static final String MARKER = "SECRETMARKER06";

  private final NotificationParamsCodec codec =
      new NotificationParamsCodec(JsonMapper.builder().build());

  @Test
  void serializeThenDeserializeRoundTrips() {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("displayId", "42");
    params.put("orgUnit", "ALP");

    String json = codec.serialize(params);
    Map<String, String> back = codec.deserialize(json);

    assertEquals(params, back);
  }

  @Test
  void serializeNullOrEmptyReturnsNull() {
    assertNull(codec.serialize(null));
    assertNull(codec.serialize(Map.of()));
  }

  @Test
  void deserializeNullOrBlankReturnsEmptyMap() {
    assertTrue(codec.deserialize(null).isEmpty());
    assertTrue(codec.deserialize("   ").isEmpty());
  }

  @Test
  void deserializeMalformedReturnsEmptyMap() {
    assertTrue(codec.deserialize("{not valid json").isEmpty());
  }

  @Test
  void malformedStoredParamsAreLoggedByPositionWithoutTheirContent() {
    String stored = "{\"title\": \"Alpha\", \"who\": " + MARKER + "}";

    List<ILoggingEvent> events = logsOf(() -> assertTrue(codec.deserialize(stored).isEmpty()));

    assertThat(events)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .isEqualTo(
                  "Failed to parse notification params JSON; returning empty map"
                      + " (exception=StreamReadException line=1 column=27)");
        });
    assertThat(LogLines.rendered(events)).doesNotContain(MARKER);
  }

  @Test
  void aSerializationFailureIsLoggedWithoutItsMessage() {
    JsonMapper failing = mock(JsonMapper.class);
    when(failing.writeValueAsString(any()))
        .thenThrow(new StreamWriteException((JsonGenerator) null, "cannot write " + MARKER));
    NotificationParamsCodec failingCodec = new NotificationParamsCodec(failing);

    List<ILoggingEvent> events =
        logsOf(() -> assertNull(failingCodec.serialize(Map.of("who", MARKER))));

    assertThat(LogLines.rendered(events))
        .contains("storing none (exception=StreamWriteException)")
        .doesNotContain(MARKER);
  }

  /**
   * Runs {@code action} with the codec's logger captured.
   *
   * @param action the codec call under test
   * @return the events the call logged
   */
  private static List<ILoggingEvent> logsOf(Runnable action) {
    Logger logger = (Logger) LoggerFactory.getLogger(NotificationParamsCodec.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      action.run();
    } finally {
      logger.detachAppender(appender);
    }
    return appender.list;
  }
}
