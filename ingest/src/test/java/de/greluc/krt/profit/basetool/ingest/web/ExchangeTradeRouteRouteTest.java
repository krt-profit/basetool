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

package de.greluc.krt.profit.basetool.ingest.web;

import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.example;
import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The trade-route catalogue and the member's stop times through both gates, with the backend relay
 * mocked: the catalogue's {@code ETag} covers all it holds (REQ-TXCH-007), an undeclared property
 * never reaches a client (REQ-TXCH-005), and both need {@code exchange.traderoutes.plan}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeTradeRouteRouteTest {

  private static final String TOKEN = "trade-route-token";
  private static final String BACKEND = "/api/v1/exchange/trade-routes";
  private static final String CATALOG = "/exchange/v1/trade-routes/catalog";
  private static final String SETTINGS = "/exchange/v1/trade-routes/settings";
  private static final Set<String> SCOPES = Set.of("exchange.connect", "exchange.traderoutes.plan");

  @Autowired private WebApplicationContext context;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService stagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeQuotas quotas;
  @MockitoBean private ExchangeIdempotency idempotency;
  @MockitoBean private ExchangeBudget budget;
  @MockitoBean private ExchangeRelay relay;

  private MockMvc mockMvc;
  private ECKey key;

  @BeforeEach
  void setUp() throws Exception {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    key = ExchangeTestSupport.newKey();
    connect(SCOPES);
    when(revocationReader.isDenied(anyString())).thenReturn(false);
  }

  @Test
  void theCatalogueCarriesAStrongEntityTag() throws Exception {
    answer("/catalog", example("trade-route-catalog/valid/small.json"));

    read(CATALOG, null)
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, matchesPattern("\"[0-9a-f]{64}\"")))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private, max-age=300"))
        .andExpect(jsonPath("$.terminals[0].place.starmapName").value("Baijini Point"));
  }

  @Test
  void aClientThatHoldsTheCatalogueGetsNoBody() throws Exception {
    answer("/catalog", example("trade-route-catalog/valid/small.json"));
    String held = entityTag();

    String body =
        read(CATALOG, held)
            .andExpect(status().isNotModified())
            .andExpect(header().string(HttpHeaders.ETAG, held))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).isEmpty();
    read(CATALOG, "\"another\"").andExpect(status().isOk());
  }

  @Test
  void anotherNameUnderTheSameDataVersionIsAnotherCatalogue() throws Exception {
    String catalogue = example("trade-route-catalog/valid/small.json");
    answer("/catalog", catalogue);
    String held = entityTag();
    answer("/catalog", catalogue.replace("Baijini Point", "Baijini Port"));

    read(CATALOG, held)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.terminals[0].place.starmapName").value("Baijini Port"));

    assertThat(entityTag()).isNotEqualTo(held);
  }

  @Test
  void anUndeclaredPropertyNeverReachesTheClient() throws Exception {
    answer(
        "/catalog",
        example("trade-route-catalog/valid/small.json")
            .replace("\"dataVersion\"", "\"rater\": \"someone\", \"dataVersion\""));

    read(CATALOG, null)
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value("BACKEND_RELAY_FAILED"));
  }

  @Test
  void theSettingsReachTheClientInMinutes() throws Exception {
    answer("/settings", example("trade-route-settings/valid/own-values.json"));

    read(SETTINGS, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stopOverheads.city").value(20))
        .andExpect(jsonPath("$.convoySurcharges.outpost").value(2));
  }

  @Test
  void aClientWithoutThePlanScopeIsRefusedBeforeTheRelay() throws Exception {
    connect(Set.of("exchange.connect", "exchange.traderoutes.read"));

    read(CATALOG, null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  private @NotNull String entityTag() throws Exception {
    return Objects.requireNonNull(
        read(CATALOG, null).andReturn().getResponse().getHeader(HttpHeaders.ETAG));
  }

  private void connect(@NotNull Set<String> scopes) throws Exception {
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                UUID.randomUUID().toString(),
                String.join(" ", scopes),
                Instant.now().minusSeconds(30)));
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithEveryArea(scopes, "2.0.0", 120));
  }

  private void answer(@NotNull String path, @NotNull String body) {
    when(relay.forward(eq(HttpMethod.GET), eq(BACKEND + path), isNull(), any(), any()))
        .thenReturn(ok(body));
  }

  private @NotNull ResultActions read(@NotNull String path, @Nullable String held)
      throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        TOKEN,
        HttpMethod.GET,
        path,
        null,
        "VerseKit/2.1.0",
        null,
        request -> {
          if (held != null) {
            request.header(HttpHeaders.IF_NONE_MATCH, held);
          }
        });
  }
}
