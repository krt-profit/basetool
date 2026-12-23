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

package de.greluc.krt.profit.basetool.backend.platform.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.http.client.FilteredHostException;
import org.springframework.boot.http.client.InetAddressFilter;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Pins the wire behaviour of the backend's {@code RestClient} on the JDK client (ADR-0204): the
 * read timeout is enforced, it speaks plain HTTP/1.1, and each builder is independent.
 */
class RestClientConfigTest {

  /**
   * A response whose headers arrive after the read timeout fails the call as a transport error
   * ({@link ResourceAccessException}) instead of hanging the scheduler thread.
   *
   * @throws Exception if the mock server cannot be started
   */
  @Test
  void aResponseSlowerThanTheReadTimeoutFailsAsATransportError() throws Exception {
    try (MockWebServer server = new MockWebServer()) {
      server.enqueue(new MockResponse().setBody("{}").setHeadersDelay(3, TimeUnit.SECONDS));
      server.start();
      RestClient client =
          RestClient.builder()
              .requestFactory(
                  RestClientConfig.jdkRequestFactory(Duration.ofSeconds(5), Duration.ofMillis(300)))
              .baseUrl(server.url("/").toString())
              .build();

      assertThatThrownBy(() -> client.get().uri("/slow").retrieve().body(String.class))
          .isInstanceOf(ResourceAccessException.class);
    }
  }

  /**
   * The JDK client defaults to HTTP/2 and would offer {@code Upgrade: h2c} on every plain-HTTP
   * request; the configured client is pinned to HTTP/1.1, so the request line says so and no
   * upgrade is offered.
   *
   * @throws Exception if the mock server cannot be started
   */
  @Test
  void theClientSpeaksHttp11WithoutAnUpgradeOffer() throws Exception {
    try (MockWebServer server = new MockWebServer()) {
      server.enqueue(new MockResponse().setBody("ok"));
      server.start();
      RestClient client =
          new RestClientConfig()
              .restClientBuilder(ObservationRegistry.NOOP)
              .baseUrl(server.url("/").toString())
              .build();

      assertThat(client.get().uri("/ping").retrieve().body(String.class)).isEqualTo("ok");

      RecordedRequest recorded = server.takeRequest(5, TimeUnit.SECONDS);
      assertThat(recorded).isNotNull();
      assertThat(recorded.getRequestLine()).endsWith("HTTP/1.1");
      assertThat(recorded.getHeader("Upgrade")).isNull();
    }
  }

  /**
   * Two builders from the configuration are independent: a base URL set on one does not appear on
   * the next, which is what lets {@code UexClient}, {@code ScWikiClient} and {@code
   * KeycloakService} each bind their own host.
   *
   * @throws Exception if the mock server cannot be started
   */
  @Test
  void eachBuilderIsIndependent() throws Exception {
    try (MockWebServer server = new MockWebServer()) {
      server.enqueue(new MockResponse().setBody("ok"));
      server.start();
      RestClientConfig config = new RestClientConfig();
      RestClient.Builder first = config.restClientBuilder(ObservationRegistry.NOOP);
      first.baseUrl("http://first.invalid");
      RestClient second =
          config
              .restClientBuilder(ObservationRegistry.NOOP)
              .baseUrl(server.url("/").toString())
              .build();

      assertThat(second.get().uri("/ping").retrieve().body(String.class)).isEqualTo("ok");
      assertThat(first).isNotSameAs(config.restClientBuilder(ObservationRegistry.NOOP));
    }
  }

  /**
   * The external builder refuses a connection to a loopback address, the case a hostile redirect or
   * a rebinding hostname would aim for; the internal builder still reaches it.
   *
   * @throws Exception if the mock server cannot be started
   */
  @Test
  void theExternalBuilderRefusesLoopbackWhileTheInternalOneReachesIt() throws Exception {
    try (MockWebServer server = new MockWebServer()) {
      server.enqueue(new MockResponse().setBody("ok"));
      server.start();
      RestClientConfig config = new RestClientConfig();
      String base = server.url("/").toString();

      RestClient external =
          config.externalRestClientBuilder(ObservationRegistry.NOOP).baseUrl(base).build();
      RestClient internal =
          config.restClientBuilder(ObservationRegistry.NOOP).baseUrl(base).build();

      assertThatThrownBy(() -> external.get().uri("/ping").retrieve().body(String.class))
          .isInstanceOf(FilteredHostException.class);
      assertThat(server.getRequestCount()).isZero();
      assertThat(internal.get().uri("/ping").retrieve().body(String.class)).isEqualTo("ok");
    }
  }

  /**
   * An external service's decimal keeps its value and scale up to the limit; a number beyond it
   * fails the read, and the other default converters stay registered.
   */
  @Test
  void theExternalBuilderLimitsTheDecimalsOfAnAnswer() {
    RestClient.Builder builder =
        new RestClientConfig().externalRestClientBuilder(ObservationRegistry.NOOP);
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    server
        .expect(requestTo("/within"))
        .andRespond(withSuccess("{\"price\":999999999999999.9999}", MediaType.APPLICATION_JSON));
    server
        .expect(requestTo("/beyond"))
        .andRespond(withSuccess("{\"price\":1E+326}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("/text")).andRespond(withSuccess("ok", MediaType.TEXT_PLAIN));
    RestClient client = builder.build();

    assertThat(client.get().uri("/within").retrieve().body(Price.class))
        .isEqualTo(new Price(new BigDecimal("999999999999999.9999")));
    assertThatThrownBy(() -> client.get().uri("/beyond").retrieve().body(Price.class))
        .isInstanceOf(RestClientException.class);
    assertThat(client.get().uri("/text").retrieve().body(String.class)).isEqualTo("ok");
  }

  /**
   * An answer with one decimal.
   *
   * @param price the decimal
   */
  record Price(BigDecimal price) {}

  /**
   * Two pages of the same endpoint share one {@code uri} tag on the timer and on the {@code
   * .active} long-task timer, which is tagged at observation start before {@link
   * ObservationPrivacyFilter} runs.
   *
   * @throws Exception if the mock server cannot be started
   */
  @Test
  void pagesOfOneEndpointShareOneUriTagOnTheActiveTimer() throws Exception {
    try (MockWebServer server = new MockWebServer()) {
      server.enqueue(new MockResponse().setBody("ok"));
      server.enqueue(new MockResponse().setBody("ok"));
      server.start();
      MeterRegistry meterRegistry = new SimpleMeterRegistry();
      ObservationRegistry observationRegistry = ObservationRegistry.create();
      observationRegistry
          .observationConfig()
          .observationHandler(
              DefaultMeterObservationHandler.builder(meterRegistry)
                  .includeActiveObservationLongTaskTimer(true)
                  .build())
          .observationFilter(new ObservationPrivacyFilter());
      RestClient client =
          new RestClientConfig()
              .restClientBuilder(observationRegistry)
              .baseUrl(server.url("/").toString())
              .build();

      client.get().uri("/api/items?page[number]=1&page[size]=200").retrieve().toBodilessEntity();
      client.get().uri("/api/items?page[number]=2&page[size]=200").retrieve().toBodilessEntity();

      assertThat(uriTags(meterRegistry, "http.client.requests.active"))
          .containsExactly("/api/items");
      assertThat(uriTags(meterRegistry, "http.client.requests")).containsExactly("/api/items");
    }
  }

  /**
   * Collects the distinct {@code uri} tag values of the meters with the given name.
   *
   * @param meterRegistry the registry to search
   * @param name the exact meter name
   * @return the distinct {@code uri} values
   */
  private static Set<String> uriTags(MeterRegistry meterRegistry, String name) {
    return meterRegistry.find(name).meters().stream()
        .map(meter -> meter.getId().getTag("uri"))
        .collect(Collectors.toSet());
  }

  /**
   * The external request factory answers a redirect with the redirect itself and never opens the
   * second connection.
   *
   * @throws Exception if the mock server cannot be started
   */
  @Test
  void theExternalFactoryFollowsNoRedirect() throws Exception {
    try (MockWebServer target = new MockWebServer();
        MockWebServer origin = new MockWebServer()) {
      target.enqueue(new MockResponse().setBody("reached"));
      target.start();
      origin.enqueue(
          new MockResponse()
              .setResponseCode(302)
              .setHeader("Location", target.url("/secret").toString()));
      origin.start();
      RestClient client =
          RestClient.builder()
              .requestFactory(
                  RestClientConfig.externalJdkRequestFactory(
                      Duration.ofSeconds(5), Duration.ofSeconds(5), InetAddressFilter.all()))
              .baseUrl(origin.url("/").toString())
              .build();

      int status =
          client.get().uri("/start").exchange((_, response) -> response.getStatusCode().value());

      assertThat(status).isEqualTo(302);
      assertThat(target.getRequestCount()).isZero();
    }
  }
}
