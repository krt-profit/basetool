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

package de.greluc.krt.profit.basetool.keycloak.spi.gate;

import de.greluc.krt.profit.basetool.keycloak.spi.http.InternalTls;
import java.io.IOException;
import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import java.time.Duration;
import javax.net.ssl.SSLContext;
import lombok.extern.jbosslog.JBossLog;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds the {@link HttpClient} with which {@link BackendAccountChecker} calls the backend over
 * HTTPS (REQ-SEC-022), trusting a configured PKCS#12 truststore and presenting Keycloak's client
 * certificate (REQ-SEC-093).
 *
 * <p>Certificate validation is never disabled: without a usable truststore the client uses the
 * default JVM truststore, and a failing handshake maps to {@link
 * BackendAccountChecker.Result#UNKNOWN}.
 */
@JBossLog
final class BackendTrustSupport {

  private BackendTrustSupport() {}

  /**
   * Builds an HTTP client on the configured internal stores, falling back to the default JVM
   * truststore when no truststore is configured or the stores cannot be loaded.
   *
   * <p>The pinned client speaks HTTP/2 over TLS 1.3 alone ({@link InternalTls}); the fallback keeps
   * the JDK defaults and presents no certificate, so the backend refuses it.
   *
   * @param connectTimeout the connection timeout for the client
   * @param stores the truststore holding the internal CA and the keystore with Keycloak's leaf
   * @return a configured {@link HttpClient}
   */
  static @NotNull HttpClient httpClient(
      @NotNull Duration connectTimeout, InternalTls.@NotNull Stores stores) {
    SSLContext sslContext = sslContext(stores);
    HttpClient.Builder builder =
        sslContext == null ? HttpClient.newBuilder() : InternalTls.httpClient(sslContext);
    return builder.connectTimeout(connectTimeout).build();
  }

  /**
   * Loads the configured stores through {@link InternalTls#context}.
   *
   * @param stores the stores; without a truststore the result is {@code null} (default trust)
   * @return the pinned {@link SSLContext}, or {@code null} to use the default JVM truststore (no
   *     truststore configured, or a load failure — never an insecure trust-all context)
   */
  private static @Nullable SSLContext sslContext(InternalTls.@NotNull Stores stores) {
    if (!stores.hasTruststore()) {
      return null;
    }
    try {
      return InternalTls.context(stores);
    } catch (GeneralSecurityException | IOException e) {
      log.warnf(
          e,
          "Failed to load the backend truststore or the client keystore (%s); the Discord"
              + " account-existence precheck will fail open until they are fixed.",
          stores);
      return null;
    }
  }
}
