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

package de.greluc.krt.profit.basetool.ingest.relay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The gateway's idle timeout for its HTTP/2 backend connections is at most half the keep-alive the
 * backend's Tomcat applies to HTTP/1.1 and HTTP/2 alike, read from the backend's {@code
 * application.yml} (ADR-0204, ADR-0439).
 */
class RelayIdleConnectionBoundTest {

  /** The JDK's documented default for {@code jdk.httpclient.keepalive.timeout}, in seconds. */
  private static final int JDK_DEFAULT_KEEPALIVE_SECONDS = 30;

  /** How much shorter than the server's keep-alive the client's idle bound has to be. */
  private static final double REQUIRED_MARGIN_FACTOR = 2.0d;

  /** The backend's {@code server.tomcat.keep-alive-timeout}, in whole seconds. */
  private static final Pattern BACKEND_KEEP_ALIVE =
      Pattern.compile("(?m)^ {4}keep-alive-timeout: (\\d+)s$");

  @Test
  void theRelayClientDropsAnIdleConnectionWellBeforeTheBackendDoes() throws IOException {
    int generalIdleSeconds =
        Integer.getInteger("jdk.httpclient.keepalive.timeout", JDK_DEFAULT_KEEPALIVE_SECONDS);
    Duration clientIdleBound =
        Duration.ofSeconds(
            Integer.getInteger("jdk.httpclient.keepalive.timeout.h2", generalIdleSeconds));
    Duration backendKeepAlive = backendKeepAlive();

    assertThat(clientIdleBound)
        .as(
            "the JDK client's HTTP/2 idle bound (%s) must be at most 1/%s of the backend's"
                + " keep-alive (%s)",
            clientIdleBound, REQUIRED_MARGIN_FACTOR, backendKeepAlive)
        .isLessThanOrEqualTo(
            Duration.ofMillis((long) (backendKeepAlive.toMillis() / REQUIRED_MARGIN_FACTOR)));
  }

  /**
   * Reads the backend's configured keep-alive from its {@code application.yml}.
   *
   * @return the keep-alive the backend's Tomcat applies to HTTP/1.1 and HTTP/2
   * @throws IOException if the file cannot be read
   */
  private static Duration backendKeepAlive() throws IOException {
    Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
    while (dir != null && !Files.exists(dir.resolve("settings.gradle.kts"))) {
      dir = dir.getParent();
    }
    assertThat(dir).as("repository root above the working directory").isNotNull();
    Matcher matcher =
        BACKEND_KEEP_ALIVE.matcher(
            Files.readString(
                dir.resolve("backend/src/main/resources/application.yml"), StandardCharsets.UTF_8));
    assertThat(matcher.find()).as("server.tomcat.keep-alive-timeout in the backend").isTrue();
    try {
      return Duration.ofSeconds(Long.parseLong(matcher.group(1)));
    } catch (NumberFormatException notALong) {
      return fail(
          "server.tomcat.keep-alive-timeout in the backend is not a whole number of seconds: %s"
              .formatted(matcher.group(1)),
          notALong);
    }
  }
}
