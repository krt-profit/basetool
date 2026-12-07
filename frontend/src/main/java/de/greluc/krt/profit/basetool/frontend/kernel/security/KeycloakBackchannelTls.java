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

package de.greluc.krt.profit.basetool.frontend.kernel.security;

import de.greluc.krt.profit.basetool.tls.InternalTls;
import java.net.http.HttpClient;
import java.time.Duration;
import javax.net.ssl.SSLContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.ssl.NoSuchSslBundleException;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.boot.ssl.SslManagerBundle;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;

/**
 * TLS key and trust for the frontend's calls to the internal Keycloak connector (REQ-SEC-014,
 * REQ-SEC-087, REQ-SEC-093).
 *
 * <p>The {@value #KEYCLOAK_TRUST_BUNDLE} bundle pins the internal certificate and holds the key the
 * frontend presents; without it the JVM trust store applies and no key is presented. Hostname
 * verification stays on, so the certificate must carry {@code dns:keycloak}.
 */
public final class KeycloakBackchannelTls {

  /** Name of the SSL bundle pinning the internal Keycloak certificate; defined in {@code prod}. */
  public static final String KEYCLOAK_TRUST_BUNDLE = "keycloak-trust";

  private KeycloakBackchannelTls() {}

  /**
   * Returns the key and trust managers of the bundle.
   *
   * @param sslBundles the registered Spring SSL bundles
   * @return the managers, or {@code null} when the bundle is absent
   */
  public static @Nullable SslManagerBundle managers(@NotNull SslBundles sslBundles) {
    try {
      return sslBundles.getBundle(KEYCLOAK_TRUST_BUNDLE).getManagers();
    } catch (NoSuchSslBundleException _) {
      return null;
    }
  }

  /**
   * Builds a JDK TLS context that trusts only the bundle's truststore and presents its key.
   *
   * @param sslBundles the registered Spring SSL bundles
   * @return the context, or {@code null} when the bundle is absent
   * @throws IllegalStateException if the bundle exists but no context can be built from it
   */
  public static @Nullable SSLContext sslContext(@NotNull SslBundles sslBundles) {
    try {
      return sslBundles.getBundle(KEYCLOAK_TRUST_BUNDLE).createSslContext();
    } catch (NoSuchSslBundleException _) {
      return null;
    }
  }

  /**
   * Builds a request factory bounded by the given timeouts: HTTP/2 over TLS 1.3 to the pinned
   * internal connector, HTTP/1.1 with the JVM defaults otherwise.
   *
   * @param sslContext the pinned TLS context, or {@code null} for the JVM default
   * @param connectTimeout maximum wait to establish the connection
   * @param readTimeout maximum wait for response bytes
   * @return the request factory
   */
  public static @NotNull ClientHttpRequestFactory requestFactory(
      @Nullable SSLContext sslContext,
      @NotNull Duration connectTimeout,
      @NotNull Duration readTimeout) {
    HttpClient.Builder builder =
        sslContext == null
            ? HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            : InternalTls.httpClient(sslContext);
    JdkClientHttpRequestFactory factory =
        new JdkClientHttpRequestFactory(builder.connectTimeout(connectTimeout).build());
    factory.setReadTimeout(readTimeout);
    return factory;
  }
}
