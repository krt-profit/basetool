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

package de.greluc.krt.profit.basetool.keycloak.spi.http;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManagerFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The transport of every SPI client to an internal TLS peer: trust pinned to the PKCS#12 truststore
 * that holds the internal CA, Keycloak's own leaf as the client certificate, TLS 1.3 only and
 * HTTP/2 negotiated through ALPN (REQ-SEC-093).
 */
public final class InternalTls {

  /** The one TLS protocol version an internal connection offers. */
  public static final String PROTOCOL = "TLSv1.3";

  /**
   * Environment variable naming the PKCS#12 truststore that holds the internal CA; unset leaves a
   * client on the default JVM trust.
   */
  public static final String TRUSTSTORE_PATH_ENV = "KRT_BACKEND_TRUSTSTORE_PATH";

  /** Environment variable holding the password of the truststore {@link #TRUSTSTORE_PATH_ENV}. */
  public static final String TRUSTSTORE_PASSWORD_ENV = "KRT_BACKEND_TRUSTSTORE_PASSWORD";

  /**
   * Environment variable naming the PKCS#12 keystore whose key entry an SPI client presents as its
   * certificate.
   */
  public static final String KEYSTORE_PATH_ENV = "KRT_CLIENT_KEYSTORE_PATH";

  /**
   * Environment variable holding the password of the keystore {@link #KEYSTORE_PATH_ENV} and of its
   * key.
   */
  public static final String KEYSTORE_PASSWORD_ENV = "KRT_CLIENT_KEYSTORE_PASSWORD";

  private static final String STORE_TYPE = "PKCS12";

  private InternalTls() {}

  /**
   * The PKCS#12 stores of an internal client: the truststore holding the internal CA and the
   * keystore whose key entry is the client certificate.
   *
   * @param truststore the truststore path; {@code null} or blank for none
   * @param truststorePassword the truststore password; {@code null} for none
   * @param keystore the keystore path; {@code null} or blank for none
   * @param keystorePassword the password of the keystore and of its key; {@code null} for none
   */
  public record Stores(
      @Nullable String truststore,
      @Nullable String truststorePassword,
      @Nullable String keystore,
      @Nullable String keystorePassword) {

    /**
     * Reads the stores from {@link #TRUSTSTORE_PATH_ENV}, {@link #TRUSTSTORE_PASSWORD_ENV}, {@link
     * #KEYSTORE_PATH_ENV} and {@link #KEYSTORE_PASSWORD_ENV}.
     *
     * @return the stores the environment names
     */
    public static @NotNull Stores fromEnvironment() {
      return new Stores(
          System.getenv(TRUSTSTORE_PATH_ENV),
          System.getenv(TRUSTSTORE_PASSWORD_ENV),
          System.getenv(KEYSTORE_PATH_ENV),
          System.getenv(KEYSTORE_PASSWORD_ENV));
    }

    /**
     * Tells whether a truststore is named.
     *
     * @return {@code true} when {@link #truststore()} is neither {@code null} nor blank
     */
    public boolean hasTruststore() {
      return truststore != null && !truststore.isBlank();
    }

    /**
     * Tells whether a keystore is named.
     *
     * @return {@code true} when {@link #keystore()} is neither {@code null} nor blank
     */
    public boolean hasKeystore() {
      return keystore != null && !keystore.isBlank();
    }

    /**
     * Describes the stores by their paths alone, so a logged instance never carries a password.
     *
     * @return the two paths
     */
    @Override
    public @NotNull String toString() {
      return "Stores[truststore=" + truststore + ", keystore=" + keystore + "]";
    }
  }

  /**
   * Derives a context that trusts exactly the truststore's certificates and presents the keystore's
   * key entry, when one is named.
   *
   * @param stores the stores; the truststore must be named
   * @return the context of an internal client
   * @throws IllegalArgumentException if no truststore is named
   * @throws IOException if a store cannot be read, is no PKCS#12 store or the password is wrong
   * @throws GeneralSecurityException if a store, its key or its trust cannot be initialised
   */
  public static @NotNull SSLContext context(@NotNull Stores stores)
      throws IOException, GeneralSecurityException {
    String truststore = stores.truststore();
    if (truststore == null || truststore.isBlank()) {
      throw new IllegalArgumentException("an internal client needs a truststore");
    }
    TrustManagerFactory trustManagerFactory =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    trustManagerFactory.init(load(Path.of(truststore), stores.truststorePassword()));
    KeyManager[] keyManagers = null;
    String keystore = stores.keystore();
    if (keystore != null && !keystore.isBlank()) {
      KeyManagerFactory keyManagerFactory =
          KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
      keyManagerFactory.init(
          load(Path.of(keystore), stores.keystorePassword()), chars(stores.keystorePassword()));
      keyManagers = keyManagerFactory.getKeyManagers();
    }
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(keyManagers, trustManagerFactory.getTrustManagers(), null);
    return context;
  }

  /**
   * Starts a JDK client builder that speaks HTTP/2 over TLS 1.3 with the given context.
   *
   * <p>Hostname verification stays on: the JDK client sets the {@code HTTPS} endpoint
   * identification on every engine it creates.
   *
   * @param sslContext the trust and key of the connection
   * @return a builder the caller finishes with its own timeouts
   */
  public static @NotNull HttpClient.Builder httpClient(@NotNull SSLContext sslContext) {
    SSLParameters parameters = sslContext.getDefaultSSLParameters();
    parameters.setProtocols(new String[] {PROTOCOL});
    return HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_2)
        .sslContext(sslContext)
        .sslParameters(parameters);
  }

  private static KeyStore load(Path store, @Nullable String password)
      throws IOException, GeneralSecurityException {
    KeyStore keyStore = KeyStore.getInstance(STORE_TYPE);
    try (InputStream in = Files.newInputStream(store)) {
      keyStore.load(in, chars(password));
    }
    return keyStore;
  }

  private static char[] chars(@Nullable String password) {
    return password == null ? new char[0] : password.toCharArray();
  }
}
