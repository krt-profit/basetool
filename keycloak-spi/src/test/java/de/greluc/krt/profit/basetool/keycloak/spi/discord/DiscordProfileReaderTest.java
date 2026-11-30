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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.keycloak.broker.provider.IdentityBrokerException;

/**
 * Tests {@link DiscordProfileReader} against an in-process HTTP server: a profile is parsed, and a
 * non-200 answer or an answer above {@link DiscordHttp#MAX_RESPONSE_BYTES} fails the login, an
 * oversized error answer included.
 */
class DiscordProfileReaderTest {

  private static final String TOKEN = "brokered-access-token";

  @Test
  void aProfileIsParsed() throws IOException {
    HttpServer server = start(200, "{\"id\":\"42\",\"username\":\"maverick\"}");
    try {
      JsonNode profile = reader(server).read(TOKEN);

      assertEquals("42", profile.get("id").asText());
      assertEquals("maverick", profile.get("username").asText());
    } finally {
      server.stop(0);
    }
  }

  @Test
  void aNonOkAnswerFailsTheLogin() throws IOException {
    HttpServer server = start(401, "{\"message\":\"401: Unauthorized\"}");
    try {
      assertThrows(IdentityBrokerException.class, () -> reader(server).read(TOKEN));
    } finally {
      server.stop(0);
    }
  }

  @Test
  void anOversizedProfileFailsTheLogin() throws IOException {
    HttpServer server = start(200, oversizedJson());
    try {
      assertThrows(IdentityBrokerException.class, () -> reader(server).read(TOKEN));
    } finally {
      server.stop(0);
    }
  }

  @Test
  void anOversizedErrorAnswerFailsTheLoginWithoutBeingBuffered() throws IOException {
    HttpServer server = start(500, oversizedJson());
    try {
      assertThrows(IdentityBrokerException.class, () -> reader(server).read(TOKEN));
    } finally {
      server.stop(0);
    }
  }

  /**
   * A JSON object larger than the byte budget.
   *
   * @return the oversized body
   */
  private static String oversizedJson() {
    return "{\"padding\":\"" + "x".repeat(DiscordHttp.MAX_RESPONSE_BYTES) + "\"}";
  }

  /**
   * Builds a reader pointed at the server's profile path.
   *
   * @param server the running server
   * @return the reader under test
   */
  private static DiscordProfileReader reader(HttpServer server) {
    return new DiscordProfileReader(
        HttpClient.newHttpClient(),
        Duration.ofSeconds(2),
        "http://127.0.0.1:" + server.getAddress().getPort() + "/users/@me");
  }

  /**
   * Starts a server that answers every request with the given status and body.
   *
   * @param status the HTTP status
   * @param body the response body
   * @return the started server
   * @throws IOException when the server cannot bind
   */
  private static HttpServer start(int status, String body) throws IOException {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status, bytes.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
          } catch (IOException ignored) {
          }
          exchange.close();
        });
    server.start();
    return server;
  }
}
