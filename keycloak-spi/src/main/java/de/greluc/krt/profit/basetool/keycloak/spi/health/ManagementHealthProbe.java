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

package de.greluc.krt.profit.basetool.keycloak.spi.health;

import de.greluc.krt.profit.basetool.keycloak.spi.http.InternalTls;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The container healthcheck of the production Keycloak: asks the TLS management interface for
 * readiness over HTTP/2 and TLS 1.3, trusting the internal truststore and presenting Keycloak's own
 * leaf as its client certificate (REQ-SEC-093).
 *
 * <p>Runs beside the server as {@code java -cp keycloak-spi.jar <this class> <url>}, reads both
 * stores through {@link InternalTls.Stores#fromEnvironment()}, and reports through its exit status
 * alone. It loads no Keycloak or logging class, so the provider jar is its whole classpath.
 */
public final class ManagementHealthProbe {

  /** Exit status of a server that answered {@code 200}. */
  static final int HEALTHY = 0;

  /** Exit status of every other outcome; the one failure status a container healthcheck defines. */
  static final int UNHEALTHY = 1;

  /** Bound on connecting and, separately, on the answer; together inside the 10 s healthcheck. */
  static final Duration TIMEOUT = Duration.ofSeconds(4);

  private ManagementHealthProbe() {}

  /**
   * Probes the readiness URL given as the only argument and exits with the outcome.
   *
   * @param args the command line: exactly one {@code https} URL
   */
  public static void main(String[] args) {
    System.exit(probe(args.length == 1 ? args[0] : null, InternalTls.Stores.fromEnvironment()));
  }

  /**
   * Requests the readiness URL once.
   *
   * @param url the readiness URL; anything but an {@code https} URL fails the probe
   * @param stores the truststore holding the internal CA and the keystore with the client
   *     certificate; a store that is not named fails the probe
   * @return {@link #HEALTHY} for a {@code 200} answer; {@link #UNHEALTHY} for any other status, a
   *     bad invocation, an unusable store, a refused handshake, a failed connection or a timeout
   */
  static int probe(@Nullable String url, InternalTls.@NotNull Stores stores) {
    if (url == null || !stores.hasTruststore() || !stores.hasKeystore()) {
      return UNHEALTHY;
    }
    try {
      URI uri = URI.create(url);
      if (!"https".equals(uri.getScheme())) {
        return UNHEALTHY;
      }
      try (HttpClient client =
          InternalTls.httpClient(InternalTls.context(stores)).connectTimeout(TIMEOUT).build()) {
        HttpResponse<Void> response =
            client.send(
                HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(),
                HttpResponse.BodyHandlers.discarding());
        return response.statusCode() == HttpURLConnection.HTTP_OK ? HEALTHY : UNHEALTHY;
      }
    } catch (IOException | GeneralSecurityException | IllegalArgumentException failure) {
      return UNHEALTHY;
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      return UNHEALTHY;
    }
  }
}
