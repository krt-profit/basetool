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

package de.greluc.krt.profit.basetool.ingest.relay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.greluc.krt.profit.basetool.ingest.gate.ExchangeGateFilter;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.support.TestLoggingProperties;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * The public catalogue relay sends the gateway's own identity and nothing of the caller, interprets
 * the answer as the member relay does and bounds its load with its own bulkhead (REQ-CATX-016).
 */
class PublicCatalogRelayTest {

  private static final String ENTRY =
      "https://backend/api/v1/exchange/public/catalog/domains/items";

  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final BulkheadRegistry bulkheads =
      BulkheadRegistry.of(
          BulkheadConfig.custom().maxConcurrentCalls(1).maxWaitDuration(Duration.ZERO).build());
  private MockRestServiceServer backend;
  private PublicCatalogRelay relay;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl("https://backend");
    backend = MockRestServiceServer.bindTo(builder).build();
    RestClient client = builder.build();
    ServiceAccountTokenProvider tokens = mock(ServiceAccountTokenProvider.class);
    when(tokens.currentToken()).thenReturn("gateway-token");
    ExchangeRefusals refusals = new ExchangeRefusals(meters, mock(ExchangeRegistryReader.class));
    CircuitBreakerRegistry breakers = CircuitBreakerRegistry.ofDefaults();
    ExchangeRelay exchangeRelay =
        new ExchangeRelay(
            client,
            tokens,
            breakers,
            bulkheads,
            refusals,
            JsonMapper.builder().build(),
            meters,
            TestLoggingProperties.defaults());
    relay = new PublicCatalogRelay(breakers, bulkheads, exchangeRelay, refusals);
  }

  @Test
  void theRelaySendsOnlyTheGatewaysIdentityAndAccept() {
    backend
        .expect(requestTo(ENTRY))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer gateway-token"))
        .andExpect(headerDoesNotExist(ExchangeRelay.ON_BEHALF_OF_HEADER))
        .andExpect(headerDoesNotExist(ExchangeRelay.CLIENT_HEADER))
        .andExpect(headerDoesNotExist(ExchangeRelay.CAPABILITIES_HEADER))
        .andExpect(headerDoesNotExist(ExchangeRelay.INSTALLATION_HEADER))
        .andExpect(headerDoesNotExist("Accept-Language"))
        .andRespond(withSuccess("{\"version\":1}", MediaType.APPLICATION_JSON));

    ExchangeRelay.Result result = relay.forward("items");

    backend.verify();
    assertThat(result.isOk()).isTrue();
    assertThat(result.body().get("version").asInt()).isEqualTo(1);
  }

  @Test
  void aRegistryCodeOfTheBackendPassesThroughAsTheMemberRelayPassesIt() {
    backend
        .expect(requestTo(ENTRY))
        .andRespond(
            withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body("{\"code\":\"EXCHANGE_DISABLED\",\"detail\":\"backend wording\"}"));

    ExchangeRelay.Result result = relay.forward("items");

    assertThat(result.status()).isEqualTo(503);
    assertThat(result.code()).isEqualTo(ExchangeRefusals.EXCHANGE_DISABLED);
    assertThat(result.detail()).isEqualTo(ExchangeGateFilter.EXCHANGE_DISABLED_DETAIL);
  }

  @Test
  void aFullBulkheadRefusesWithoutRelaying() {
    Bulkhead bulkhead = bulkheads.bulkhead(PublicCatalogRelay.BULKHEAD);
    assertThat(bulkhead.tryAcquirePermission()).isTrue();
    try {
      ExchangeRelay.Result result = relay.forward("items");

      assertThat(result.status()).isEqualTo(503);
      assertThat(result.code()).isEqualTo(ExchangeRefusals.RELAY_BUSY);
    } finally {
      bulkhead.onComplete();
    }
    backend.verify();
  }
}
