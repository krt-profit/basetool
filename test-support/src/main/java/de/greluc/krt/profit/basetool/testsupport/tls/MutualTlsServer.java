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
import de.greluc.krt.profit.basetool.tls.ServiceAllowListSslImplementation;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.Serial;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslBundleKey;
import org.springframework.boot.ssl.SslStoreBundle;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.Http2;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.WebServer;

/**
 * A Boot Tomcat on loopback that serves the backend test leaf over TLS 1.3 and HTTP/2 the way a
 * production application port does, and the client material that talks to it (REQ-SEC-093).
 */
public final class MutualTlsServer implements AutoCloseable {

  /** The path the server answers with {@code 503}; every other path answers {@code 200}. */
  public static final String DOWN = "/down";

  /** A path the server answers with {@code 200}. */
  public static final String READY = "/ready";

  /** The service whose test leaf the server presents; it names {@code localhost}. */
  private static final String SERVER_SERVICE = "backend";

  /** The running server. */
  private final WebServer server;

  private MutualTlsServer(WebServer server) {
    this.server = server;
  }

  /**
   * Starts a server that requires a client certificate the test CA issued.
   *
   * @param implementation the allow-list the port installs, or {@code null} for Tomcat's own JSSE
   * @return the running server
   */
  public static @NotNull MutualTlsServer requiringClients(
      @Nullable Class<? extends ServiceAllowListSslImplementation> implementation) {
    return start(Ssl.ClientAuth.NEED, true, implementation);
  }

  /**
   * Starts a server with the given client verification.
   *
   * @param clientAuth whether the port asks for a client certificate
   * @param withTruststore whether the port is given the test CA as its truststore
   * @param implementation the allow-list the port installs, or {@code null} for Tomcat's own JSSE
   * @return the running server
   * @throws RuntimeException if Tomcat refuses to start the port
   */
  public static @NotNull MutualTlsServer start(
      Ssl.@NotNull ClientAuth clientAuth,
      boolean withTruststore,
      @Nullable Class<? extends ServiceAllowListSslImplementation> implementation) {
    TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
    factory.setAddress(InetAddress.getLoopbackAddress());
    Ssl ssl = new Ssl();
    ssl.setKeyStore(TestTlsMaterial.keystore(SERVER_SERVICE).toUri().toString());
    ssl.setKeyStorePassword(TestTlsMaterial.PASSWORD);
    ssl.setKeyStoreType(TestTlsMaterial.STORE_TYPE);
    ssl.setKeyAlias(TestTlsMaterial.KEY_ALIAS);
    ssl.setEnabledProtocols(new String[] {InternalTls.PROTOCOL});
    ssl.setClientAuth(clientAuth);
    if (withTruststore) {
      ssl.setTrustStore(TestTlsMaterial.truststore().toUri().toString());
      ssl.setTrustStorePassword(TestTlsMaterial.PASSWORD);
      ssl.setTrustStoreType(TestTlsMaterial.STORE_TYPE);
    }
    factory.setSsl(ssl);
    Http2 http2 = new Http2();
    http2.setEnabled(true);
    factory.setHttp2(http2);
    if (implementation != null) {
      ServiceAllowListSslImplementation.installing(implementation).customize(factory);
    }
    WebServer server =
        factory.getWebServer(
            context -> context.addServlet("status", new StatusServlet()).addMapping("/*"));
    try {
      server.start();
    } catch (RuntimeException e) {
      server.stop();
      throw e;
    }
    return new MutualTlsServer(server);
  }

  /**
   * Builds a client context that presents a service's test leaf and trusts the test CA.
   *
   * @param service the service whose keystore to present
   * @return the context
   * @throws GeneralSecurityException if the stores cannot be turned into managers
   */
  public static @NotNull SSLContext presenting(@NotNull String service)
      throws GeneralSecurityException {
    KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    keys.init(
        TestTlsMaterial.load(TestTlsMaterial.keystore(service)),
        TestTlsMaterial.PASSWORD.toCharArray());
    return InternalTls.context(keys.getKeyManagers(), caTrust());
  }

  /**
   * Builds a client context that trusts the test CA and presents no certificate.
   *
   * @return the context
   * @throws GeneralSecurityException if the truststore cannot be turned into managers
   */
  public static @NotNull SSLContext anonymous() throws GeneralSecurityException {
    return InternalTls.context(null, caTrust());
  }

  /**
   * Builds the SSL bundle a production client reads: the service's key entry and the test CA.
   *
   * @param service the service whose keystore the bundle presents
   * @return the bundle
   */
  public static @NotNull SslBundle clientBundle(@NotNull String service) {
    return SslBundle.of(
        SslStoreBundle.of(
            TestTlsMaterial.load(TestTlsMaterial.keystore(service)),
            TestTlsMaterial.PASSWORD,
            TestTlsMaterial.load(TestTlsMaterial.truststore())),
        SslBundleKey.of(TestTlsMaterial.PASSWORD, TestTlsMaterial.KEY_ALIAS));
  }

  /**
   * Resolves a path on this server.
   *
   * @param path the absolute path
   * @return the {@code https} URI on {@code localhost}, a name the server's test leaf carries
   */
  public @NotNull URI uri(@NotNull String path) {
    return URI.create("https://localhost:" + server.getPort() + path);
  }

  /** Stops the server. */
  @Override
  public void close() {
    server.stop();
  }

  private static TrustManager[] caTrust() throws GeneralSecurityException {
    KeyStore truststore = TestTlsMaterial.load(TestTlsMaterial.truststore());
    TrustManagerFactory trust =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    trust.init(truststore);
    return trust.getTrustManagers();
  }

  /** Answers {@code 503} on {@link #DOWN} and {@code 200} on every other path. */
  private static final class StatusServlet extends HttpServlet {

    @Serial private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) {
      response.setStatus(
          DOWN.equals(request.getRequestURI())
              ? HttpURLConnection.HTTP_UNAVAILABLE
              : HttpURLConnection.HTTP_OK);
    }
  }
}
