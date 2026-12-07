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

import java.net.http.HttpClient;
import java.security.GeneralSecurityException;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManager;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The transport of every client to an internal TLS peer: TLS 1.3 only, HTTP/2 negotiated through
 * ALPN, and the service's own certificate presented when the peer asks for one (REQ-SEC-093).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class InternalTls {

  /** The one TLS protocol version an internal connection offers. */
  public static final String PROTOCOL = "TLSv1.3";

  /**
   * Creates a context from the service's own key and the peers it trusts.
   *
   * @param keyManagers the certificate the client presents; {@code null} presents none
   * @param trustManagers the trust of the connection; {@code null} trusts the JVM defaults
   * @return an initialised context
   * @throws GeneralSecurityException if the JVM offers no TLS context or the managers are refused
   */
  public static @NotNull SSLContext context(
      KeyManager @Nullable [] keyManagers, TrustManager @Nullable [] trustManagers)
      throws GeneralSecurityException {
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(keyManagers, trustManagers, null);
    return context;
  }

  /**
   * Starts a JDK client builder that speaks HTTP/2 over TLS 1.3 with the given context.
   *
   * <p>Hostname verification stays on: the JDK client sets the {@code HTTPS} endpoint
   * identification on every engine it creates.
   *
   * @param sslContext the key and trust of the connection
   * @return a builder the caller finishes with its own timeouts
   */
  public static @NotNull HttpClient.Builder httpClient(@NotNull SSLContext sslContext) {
    return HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_2)
        .sslContext(sslContext)
        .sslParameters(parameters(sslContext));
  }

  /**
   * Returns the context's default parameters restricted to {@link #PROTOCOL}.
   *
   * @param sslContext the context whose defaults are the starting point
   * @return fresh parameters offering TLS 1.3 alone
   */
  public static @NotNull SSLParameters parameters(@NotNull SSLContext sslContext) {
    SSLParameters parameters = sslContext.getDefaultSSLParameters();
    parameters.setProtocols(new String[] {PROTOCOL});
    return parameters;
  }
}
