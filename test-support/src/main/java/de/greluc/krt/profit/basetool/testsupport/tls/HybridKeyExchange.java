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

package de.greluc.krt.profit.basetool.testsupport.tls;

import de.greluc.krt.profit.basetool.tls.InternalTls;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A TLS 1.3 client that offers the hybrid post-quantum group {@value #GROUP} and no other, so its
 * handshake completes only with a server that negotiates that group (REQ-SEC-093).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class HybridKeyExchange {

  /** The hybrid post-quantum named group every internal TLS server offers first. */
  public static final String GROUP = "X25519MLKEM768";

  /** The longest a probe waits for the server's answer, in milliseconds. */
  private static final int READ_TIMEOUT_MILLIS = 10_000;

  /** The endpoint identification that requires the server's leaf to name the dialled host. */
  private static final String ENDPOINT_IDENTIFICATION = "HTTPS";

  /**
   * Restricts parameters to TLS 1.3 and the hybrid group alone.
   *
   * @param parameters the parameters to restrict, changed in place
   * @return the same parameters
   */
  public static @NotNull SSLParameters restrict(@NotNull SSLParameters parameters) {
    parameters.setProtocols(new String[] {InternalTls.PROTOCOL});
    parameters.setNamedGroups(new String[] {GROUP});
    return parameters;
  }

  /**
   * Connects offering the hybrid group alone, sends a request and reads the first line of the
   * answer, which arrives only once the server has accepted the handshake and the client's leaf.
   *
   * @param context the key and trust of the connection
   * @param host the server's host, which its leaf must name
   * @param port the server's TLS port
   * @param request the bytes to send, in UTF-8
   * @return the first line the server answers, {@code null} when it closes without answering
   * @throws IOException if the handshake fails, the server's leaf does not name {@code host}, the
   *     server refuses the connection or no answer arrives in time
   */
  public static @Nullable String firstLine(
      @NotNull SSLContext context, @NotNull String host, int port, @NotNull String request)
      throws IOException {
    try (SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket(host, port)) {
      socket.setSoTimeout(READ_TIMEOUT_MILLIS);
      SSLParameters parameters = restrict(socket.getSSLParameters());
      parameters.setEndpointIdentificationAlgorithm(ENDPOINT_IDENTIFICATION);
      socket.setSSLParameters(parameters);
      socket.startHandshake();
      OutputStream out = socket.getOutputStream();
      out.write(request.getBytes(StandardCharsets.UTF_8));
      out.flush();
      try (BufferedReader answer =
          new BufferedReader(
              new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
        return answer.readLine();
      }
    }
  }
}
