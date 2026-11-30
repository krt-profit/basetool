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

import com.fasterxml.jackson.databind.JsonNode;
import de.greluc.krt.profit.basetool.keycloak.spi.http.BoundedResponseBodyHandlers;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.keycloak.broker.provider.IdentityBrokerException;
import org.keycloak.util.JsonSerialization;

/**
 * Reads the brokered user's Discord profile ({@code GET /users/@me}) with the user's own token,
 * reading at most {@link DiscordHttp#MAX_RESPONSE_BYTES} of any answer, an error answer included.
 * Never logs the token or the profile.
 */
@RequiredArgsConstructor
public class DiscordProfileReader {

  /** The HTTP client used for the Discord call. */
  private final @NotNull HttpClient httpClient;

  /** Per-request timeout. */
  private final @NotNull Duration requestTimeout;

  /** The profile endpoint, {@link DiscordIdentityProvider#PROFILE_URL} in production. */
  private final @NotNull String profileUrl;

  /**
   * Reads and parses the profile.
   *
   * @param accessToken the user's brokered Discord access token
   * @return the parsed profile
   * @throws IdentityBrokerException when Discord answers other than HTTP 200, the answer exceeds
   *     the byte budget or is not JSON, or the call fails or is interrupted
   */
  public @NotNull JsonNode read(@NotNull String accessToken) {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(profileUrl))
            .timeout(requestTimeout)
            .header("Authorization", "Bearer " + accessToken)
            .header("Accept", "application/json")
            .GET()
            .build();
    try {
      HttpResponse<String> response =
          httpClient.send(
              request, BoundedResponseBodyHandlers.utf8(DiscordHttp.MAX_RESPONSE_BYTES));
      if (response.statusCode() != 200) {
        throw new IdentityBrokerException(
            "Discord profile request returned HTTP " + response.statusCode());
      }
      JsonNode profile = JsonSerialization.readValue(response.body(), JsonNode.class);
      if (profile == null) {
        throw new IdentityBrokerException("Discord returned an empty user profile");
      }
      return profile;
    } catch (IOException e) {
      throw new IdentityBrokerException("Could not obtain the Discord user profile", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IdentityBrokerException("Interrupted while obtaining the Discord user profile", e);
    }
  }
}
