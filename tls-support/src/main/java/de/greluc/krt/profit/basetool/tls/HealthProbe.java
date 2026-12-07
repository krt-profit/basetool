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

package de.greluc.krt.profit.basetool.tls;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.time.Duration;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The container healthcheck of an application: asks the server's readiness endpoint over HTTP/2 and
 * TLS 1.3, verifying the server and presenting the container's own certificate (REQ-SEC-093).
 *
 * <p>Runs beside the server as {@code java -cp tls-support.jar <this class> <url>}. It reads the
 * keystore the server itself serves from {@value #KEYSTORE_ENV} and its password from {@value
 * #PASSWORD_ENV}: the key entry is the client certificate, the trusted entries are the trust. It
 * reports through its exit status alone and loads no class outside this library and the JDK.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class HealthProbe {

  /** Environment variable holding the server keystore as a path or a {@code file:} URL. */
  static final String KEYSTORE_ENV = "SERVER_SSL_KEY_STORE";

  /** Environment variable holding the password of the keystore {@link #KEYSTORE_ENV}. */
  static final String PASSWORD_ENV = "SERVER_SSL_KEY_STORE_PASSWORD";

  /** Exit status of a server that answered {@code 200}. */
  static final int HEALTHY = 0;

  /** Exit status of every other outcome; the one failure status a container healthcheck defines. */
  static final int UNHEALTHY = 1;

  /** Bound on connecting and, separately, on the answer; together inside the 5 s healthcheck. */
  static final Duration TIMEOUT = Duration.ofSeconds(2);

  private static final String FILE_PREFIX = "file:";

  /**
   * Probes the readiness URL given as the only argument and exits with the outcome.
   *
   * @param args the command line: exactly one {@code https} URL
   */
  public static void main(String[] args) {
    System.exit(
        probe(
            args.length == 1 ? args[0] : null,
            System.getenv(KEYSTORE_ENV),
            System.getenv(PASSWORD_ENV)));
  }

  /**
   * Requests the readiness URL once.
   *
   * @param url the readiness URL; anything but an {@code https} URL fails the probe
   * @param keystore the server keystore as a path or a {@code file:} URL; any other location fails
   *     the probe
   * @param password the keystore password; {@code null} fails the probe
   * @return {@link #HEALTHY} for a {@code 200} answer; {@link #UNHEALTHY} for any other status, a
   *     bad invocation, an unreadable keystore, a refused handshake, a failed connection or a
   *     timeout
   */
  static int probe(@Nullable String url, @Nullable String keystore, @Nullable String password) {
    Path keystorePath = keystorePath(keystore);
    if (url == null || keystorePath == null || password == null) {
      return UNHEALTHY;
    }
    try {
      URI uri = URI.create(url);
      if (!"https".equals(uri.getScheme())) {
        return UNHEALTHY;
      }
      try (HttpClient client =
          InternalTls.httpClient(ownContext(keystorePath, password.toCharArray()))
              .connectTimeout(TIMEOUT)
              .build()) {
        HttpResponse<Void> response =
            client.send(
                HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(),
                HttpResponse.BodyHandlers.discarding());
        return response.statusCode() == HttpURLConnection.HTTP_OK ? HEALTHY : UNHEALTHY;
      }
    } catch (IOException | GeneralSecurityException | IllegalArgumentException _) {
      return UNHEALTHY;
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
      return UNHEALTHY;
    }
  }

  /**
   * Resolves the keystore location the server reads.
   *
   * @param location a path or a {@code file:} URL
   * @return the path, or {@code null} for a missing location or one with another scheme
   */
  static @Nullable Path keystorePath(@Nullable String location) {
    if (location == null || location.isBlank()) {
      return null;
    }
    if (location.startsWith(FILE_PREFIX)) {
      return Path.of(location.substring(FILE_PREFIX.length()));
    }
    return location.indexOf(':') > 1 ? null : Path.of(location);
  }

  /**
   * Builds a context that presents the keystore's key and trusts the keystore's trusted entries.
   *
   * @param keystore the PKCS#12 keystore
   * @param password its password
   * @return the client context
   * @throws IOException if the keystore cannot be read or the password is wrong
   * @throws GeneralSecurityException if the store or its managers cannot be initialised
   */
  private static @NotNull SSLContext ownContext(@NotNull Path keystore, char @NotNull [] password)
      throws IOException, GeneralSecurityException {
    KeyStore store = KeyStore.getInstance("PKCS12");
    try (InputStream in = Files.newInputStream(keystore)) {
      store.load(in, password);
    }
    KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    keys.init(store, password);
    TrustManagerFactory trust =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    trust.init(store);
    return InternalTls.context(keys.getKeyManagers(), trust.getTrustManagers());
  }
}
