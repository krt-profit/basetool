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

package de.greluc.krt.profit.basetool.frontend.kernel.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.SocketAddress;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.Http2SslContextSpec;
import reactor.netty.http.HttpProtocol;
import reactor.netty.http.server.HttpServer;

/**
 * Verifies over a real TLS handshake that the frontend's backend clients negotiate HTTP/2 via ALPN
 * over TLS 1.3 (ADR-0161, ADR-0439), using the committed test TLS material (ADR-0139).
 */
@SpringBootTest
class WebClientHttp2NegotiationTest {

  /** The request/response client — the hop §8.1 is about. */
  @Autowired private WebClient liveSyncAuthWebClient;

  /** The SSE relay's client, which multiplexes its streams over HTTP/2 like the API client. */
  @Autowired private WebClient sseWebClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  /**
   * The route that holds its response open, so that concurrent calls overlap for certain.
   *
   * <p>Without a leading slash in the comparison below because Reactor Netty reports {@code path()}
   * without one; the {@code endsWith} on the raw URI is the belt to that braces.
   */
  private static final String SLOW_PATH = "slow";

  /** How long {@link #SLOW_PATH} holds a response. Long enough to dominate scheduling jitter. */
  private static final Duration HOLD = Duration.ofMillis(400);

  /** The ALPN protocol the server saw on the connection that carried the last request. */
  private static final AtomicReference<String> negotiated = new AtomicReference<>("none");

  /** The TLS version the server saw on the connection that carried the last request. */
  private static final AtomicReference<String> tlsVersion = new AtomicReference<>("none");

  /**
   * The distinct peer addresses the server saw, which counts the TCP connections opened on both
   * protocols.
   */
  private static final Set<SocketAddress> peers = ConcurrentHashMap.newKeySet();

  private static DisposableServer server;

  /**
   * Addresses the clients to the local server, the only origin they send to.
   *
   * @param registry the dynamic property registry
   */
  @DynamicPropertySource
  static void backendUrl(DynamicPropertyRegistry registry) {
    registry.add("app.backend-url", () -> "https://127.0.0.1:" + server().port());
  }

  @BeforeEach
  void resetObservations() {
    negotiated.set("none");
    tlsVersion.set("none");
    peers.clear();
  }

  @AfterAll
  static void stopServer() {
    if (server != null) {
      server.disposeNow(Duration.ofSeconds(10));
      server = null;
    }
  }

  /**
   * Binds the TLS server on first use, so the context can read its port.
   *
   * @return the bound server
   */
  private static synchronized DisposableServer server() {
    if (server == null) {
      server = bind();
    }
    return server;
  }

  /**
   * Binds a TLS server offering h2 and HTTP/1.1 that records the protocol and peer of every call.
   *
   * @return the bound server
   */
  private static DisposableServer bind() {
    return HttpServer.create()
        .host("127.0.0.1")
        .port(0)
        .protocol(HttpProtocol.H2, HttpProtocol.HTTP11)
        .secure(spec ->
            spec.sslContext(
                (reactor.netty.tcp.SslProvider.GenericSslContextSpec<?>)
                    Http2SslContextSpec.forServer(TestTls.serverKeyManagerFactory())))
        .handle((request, response) -> {
          request.withConnection(connection -> {
            negotiated.set(WebClientTestSupport.applicationProtocol(connection.channel()));
            tlsVersion.set(WebClientTestSupport.tlsProtocol(connection.channel()));
            peers.add(connection.channel().remoteAddress());
          });
          Mono<String> body = Mono.just("ok");
          if (SLOW_PATH.equals(request.path()) || request.uri().endsWith(SLOW_PATH)) {
            body = body.delayElement(HOLD);
          }
          return response.header("Content-Type", "text/plain").sendString(body);
        })
        .bindNow();
  }

  @Test
  @DisplayName("the request/response client negotiates HTTP/2 over TLS 1.3")
  void requestClientNegotiatesHttp2() {
    assertThat(get(liveSyncAuthWebClient)).isEqualTo("ok");

    assertThat(negotiated.get()).isEqualTo("h2");
    assertThat(tlsVersion.get()).isEqualTo("TLSv1.3");
  }

  @Test
  @DisplayName("the SSE relay negotiates HTTP/2 over TLS 1.3 as well")
  void streamingClientNegotiatesHttp2() {
    assertThat(get(sseWebClient)).isEqualTo("ok");

    assertThat(negotiated.get()).isEqualTo("h2");
    assertThat(tlsVersion.get()).isEqualTo("TLSv1.3");
  }

  @Test
  @DisplayName("forty concurrent calls ride a handful of connections, not forty")
  void concurrentCallsAreMultiplexed() {
    fire(liveSyncAuthWebClient);

    assertThat(negotiated.get()).isEqualTo("h2");
    assertThat(peers)
        .as("40 overlapping calls at 20 streams per connection, one socket per peer address")
        .hasSizeBetween(2, 3);
  }

  @Test
  @DisplayName("forty concurrent SSE streams share one connection")
  void concurrentStreamsShareOneConnection() {
    fire(sseWebClient);

    assertThat(negotiated.get()).isEqualTo("h2");
    assertThat(peers)
        .as(
            "40 overlapping streams at %s per connection",
            WebClientConfig.SSE_STREAMS_PER_CONNECTION)
        .hasSize(1);
  }

  /**
   * Fires forty overlapping calls at the slow route and waits for the last of them.
   *
   * @param client the client under test
   */
  private void fire(WebClient client) {
    Flux.range(0, 40)
        .flatMap(
            i ->
                client
                    .get()
                    .uri(slowUri())
                    .retrieve()
                    .bodyToMono(String.class)
                    .subscribeOn(reactor.core.scheduler.Schedulers.parallel()),
            40)
        .blockLast(Duration.ofSeconds(30));
  }

  /**
   * The path of the route that holds its response.
   *
   * @return the slow probe path, resolved against the clients' base URL
   */
  private static String slowUri() {
    return "/" + SLOW_PATH;
  }

  /**
   * Performs one GET against the local server and returns the body.
   *
   * @param client the client under test
   * @return the response body
   */
  private String get(WebClient client) {
    return client
        .get()
        .uri(uri())
        .retrieve()
        .bodyToMono(String.class)
        .block(Duration.ofSeconds(20));
  }

  /**
   * The path of the local probe endpoint.
   *
   * @return the probe path, resolved against the clients' base URL
   */
  private static String uri() {
    return "/probe";
  }
}
