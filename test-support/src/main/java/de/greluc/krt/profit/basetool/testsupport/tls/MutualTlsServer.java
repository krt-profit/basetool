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
import de.greluc.krt.profit.basetool.tls.ServiceAllowListTrustManager;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.Serial;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import org.apache.tomcat.util.net.SSLSupport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslBundleKey;
import org.springframework.boot.ssl.SslStoreBundle;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.Http2;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.WebServer;

/**
 * A Boot Tomcat on loopback that serves the backend test leaf over TLS 1.3 and HTTP/2 the way a
 * production application port does, records the transport of every request it answers, and the
 * client material that talks to it (REQ-SEC-093).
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

  /** The requests the server answered, oldest first. */
  private final Queue<Received> received;

  /** The bodies the server answers with, by path. */
  private final Map<String, Content> contents;

  private MutualTlsServer(
      WebServer server, Queue<Received> received, Map<String, Content> contents) {
    this.server = server;
    this.received = received;
    this.contents = contents;
  }

  /**
   * A body the server answers a path with.
   *
   * @param type the {@code Content-Type} of the body
   * @param body the body, written as UTF-8
   */
  private record Content(String type, String body) {}

  /**
   * A request the server answered, with the transport it arrived over.
   *
   * @param method the HTTP method
   * @param path the request path
   * @param httpProtocol the HTTP version, such as {@code HTTP/2.0}
   * @param tlsProtocol the negotiated TLS version, such as {@code TLSv1.3}
   * @param clientService the service the client's leaf names, {@code null} when it presented none
   */
  public record Received(
      @NotNull String method,
      @NotNull String path,
      @NotNull String httpProtocol,
      @Nullable String tlsProtocol,
      @Nullable String clientService) {}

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
   * Starts a server with the given client verification that offers TLS 1.3 alone.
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
    return start(clientAuth, withTruststore, implementation, InternalTls.PROTOCOL);
  }

  /**
   * Starts a server with the given client verification that offers one TLS version.
   *
   * @param clientAuth whether the port asks for a client certificate
   * @param withTruststore whether the port is given the test CA as its truststore
   * @param implementation the allow-list the port installs, or {@code null} for Tomcat's own JSSE
   * @param protocol the one TLS version the port offers, such as {@code TLSv1.2}
   * @return the running server
   * @throws RuntimeException if Tomcat refuses to start the port
   */
  public static @NotNull MutualTlsServer start(
      Ssl.@NotNull ClientAuth clientAuth,
      boolean withTruststore,
      @Nullable Class<? extends ServiceAllowListSslImplementation> implementation,
      @NotNull String protocol) {
    TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
    factory.setAddress(InetAddress.getLoopbackAddress());
    Ssl ssl = new Ssl();
    ssl.setKeyStore(TestTlsMaterial.keystore(SERVER_SERVICE).toUri().toString());
    ssl.setKeyStorePassword(TestTlsMaterial.PASSWORD);
    ssl.setKeyStoreType(TestTlsMaterial.STORE_TYPE);
    ssl.setKeyAlias(TestTlsMaterial.KEY_ALIAS);
    ssl.setEnabledProtocols(new String[] {protocol});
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
    Queue<Received> received = new ConcurrentLinkedQueue<>();
    Map<String, Content> contents = new ConcurrentHashMap<>();
    WebServer server =
        factory.getWebServer(context ->
            context.addServlet("status", new StatusServlet(received, contents)).addMapping("/*"));
    try {
      server.start();
    } catch (RuntimeException e) {
      server.stop();
      throw e;
    }
    return new MutualTlsServer(server, received, contents);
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

  /**
   * Answers every later request for a path with {@code 200} and the given body.
   *
   * @param path the absolute path, other than {@link #DOWN}
   * @param contentType the {@code Content-Type} of the body
   * @param body the body, written as UTF-8
   */
  public void serve(@NotNull String path, @NotNull String contentType, @NotNull String body) {
    contents.put(path, new Content(contentType, body));
  }

  /**
   * Returns the requests the server has answered so far.
   *
   * @return a snapshot, oldest first
   */
  public @NotNull @Unmodifiable List<Received> received() {
    return List.copyOf(received);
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

  /**
   * Records every request and answers {@code 503} on {@link #DOWN} and {@code 200} on every other
   * path, whatever the method, with the body {@link #serve} set for the path.
   */
  private static final class StatusServlet extends HttpServlet {

    @Serial private static final long serialVersionUID = 1L;

    /** The server's record of answered requests. */
    private final transient Queue<Received> received;

    /** The bodies the server answers with, by path. */
    private final transient Map<String, Content> contents;

    StatusServlet(Queue<Received> received, Map<String, Content> contents) {
      this.received = received;
      this.contents = contents;
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
        throws IOException {
      request.getInputStream().readAllBytes();
      received.add(
          new Received(
              request.getMethod(),
              request.getRequestURI(),
              request.getProtocol(),
              (String) request.getAttribute(SSLSupport.SECURE_PROTOCOL_KEY),
              clientService(request)));
      if (DOWN.equals(request.getRequestURI())) {
        response.setStatus(HttpURLConnection.HTTP_UNAVAILABLE);
        return;
      }
      response.setStatus(HttpURLConnection.HTTP_OK);
      Content content = contents.get(request.getRequestURI());
      if (content != null) {
        response.setContentType(content.type());
        response.getOutputStream().write(content.body().getBytes(StandardCharsets.UTF_8));
      }
    }

    private static @Nullable String clientService(HttpServletRequest request) {
      return request.getAttribute(SSLSupport.CERTIFICATE_KEY) instanceof X509Certificate[] chain
              && chain.length > 0
          ? ServiceAllowListTrustManager.serviceName(chain[0])
          : null;
    }
  }
}
