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

package de.greluc.krt.profit.basetool.keycloak.spi.discord;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.time.Duration;
import org.jetbrains.annotations.Nullable;

/**
 * The single HTTP client for all calls to the public Discord API, shared by {@link
 * DiscordIdentityProvider} and {@link
 * de.greluc.krt.profit.basetool.keycloak.spi.gate.DiscordMembershipChecker} to keep one connection
 * pool.
 */
public final class DiscordHttp {

  /** Connect and per-request timeout for every Discord call. */
  public static final Duration TIMEOUT = Duration.ofSeconds(10);

  /** The shared client; default trust (Discord presents a publicly-trusted certificate). */
  public static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

  /**
   * Byte budget for every Discord response body, error bodies included; a larger body fails the
   * call instead of being buffered.
   */
  public static final int MAX_RESPONSE_BYTES = 65_536;

  /** The only scheme a Discord API base URL may use. */
  private static final String API_SCHEME = "https";

  /** The only host a Discord API base URL may name. */
  private static final String API_HOST = "discord.com";

  /** The default HTTPS port, the only explicit port a Discord API base URL may carry. */
  private static final int HTTPS_PORT = 443;

  private DiscordHttp() {}

  /**
   * Whether a configured Discord API base URL points at the public Discord API over HTTPS: scheme
   * {@code https}, host {@code discord.com}, no user info and the default port.
   *
   * @param apiBaseUrl the configured base URL; {@code null} or unparseable yields {@code false}
   * @return {@code true} when calls carrying the user's token may be sent to it
   */
  public static boolean isDiscordApi(@Nullable String apiBaseUrl) {
    if (apiBaseUrl == null) {
      return false;
    }
    try {
      URI uri = new URI(apiBaseUrl.trim());
      return API_SCHEME.equalsIgnoreCase(uri.getScheme())
          && API_HOST.equalsIgnoreCase(uri.getHost())
          && uri.getUserInfo() == null
          && (uri.getPort() == -1 || uri.getPort() == HTTPS_PORT);
    } catch (URISyntaxException invalid) {
      return false;
    }
  }
}
