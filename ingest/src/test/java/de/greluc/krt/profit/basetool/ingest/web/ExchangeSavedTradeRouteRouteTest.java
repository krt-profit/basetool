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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.relay.RefusalHints;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The saved trade routes through both gates, with the backend relay mocked (REQ-TXCH-017): a write
 * takes a key and a quota unit, names a job result only and answers under the family's codes.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeSavedTradeRouteRouteTest {

  private static final String TOKEN = "saved-trade-route-token";
  private static final String BACKEND = "/api/v1/exchange/trade-routes/saved-routes";
  private static final String ROUTE = "/exchange/v1/trade-routes/saved-routes";
  private static final String ID = "8c2f3d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f";
  private static final String WRITE = "saved-trade-route-write--";
  private static final String CREATE = WRITE + "create/valid/iron-run.json";
  private static final String WRITTEN = WRITE + "written/valid/saved.json";
  private static final Set<String> SCOPES =
      Set.of("exchange.connect", "exchange.traderoutes.read", "exchange.traderoutes.write");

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
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                UUID.randomUUID().toString(),
                String.join(" ", SCOPES),
                Instant.now().minusSeconds(30)));
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithEveryArea(SCOPES, "2.0.0", 120));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
    when(quotas.countWrite(anyString(), anyString()))
        .thenReturn(new ExchangeQuotas.Counted("ingest:xch:quota:saved", 1L));
    when(idempotency.claim(anyString())).thenReturn(Optional.of("claim-token"));
    when(budget.reserve(anyString(), anyString(), anyString(), anyLong(), any())).thenReturn(true);
    when(budget.settle(
            anyString(), anyString(), anyString(), anyLong(), anyString(), anyLong(), any()))
        .thenReturn(true);
  }

  @Test
  void theReadsAnswerTheMembersRoutes() throws Exception {
    relayed(HttpMethod.GET, "", ok(example("saved-trade-route-list/valid/one-withheld.json")));
    relayed(HttpMethod.GET, "/" + ID, ok(example("saved-trade-route/valid/iron-run.json")));

    call(HttpMethod.GET, "", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[1].figuresWithheld").value(true));
    call(HttpMethod.GET, "/" + ID, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.route.profit").value(88000));

    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @Test
  void aSaveIsCreatedUnderAKeyAndAQuotaUnit() throws Exception {
    relayed(HttpMethod.POST, "", ok(example(WRITTEN)));

    call(HttpMethod.POST, "", example(CREATE))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(ID));

    verify(quotas).countWrite(anyString(), anyString());
    verify(quotas, never()).countTradeRouteJob(anyString(), anyString());
    verify(idempotency).claim(anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "label, label/valid/new-name.json, written/valid/saved.json",
    "content, content/valid/next-result.json, written/valid/saved.json",
    "delete, delete/valid/delete.json, deleted/valid/deleted.json"
  })
  void aChangeIsRelayedToItsRoute(String change, String body, String answer) throws Exception {
    relayed(HttpMethod.POST, "/" + ID + "/" + change, ok(example(WRITE + answer)));

    call(HttpMethod.POST, "/" + ID + "/" + change, example(WRITE + body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(ID));

    verify(quotas).countWrite(anyString(), anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "'', create/invalid/own-stops.json",
    "'', create/invalid/own-plan.json",
    "'', create/invalid/blank-name.json",
    "/8c2f3d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f/label, label/invalid/no-counter.json",
    "/8c2f3d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f/content, content/invalid/own-price.json",
    "/8c2f3d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f/delete, delete/invalid/no-counter.json"
  })
  void aBodyWithARouteOfItsOwnNeverReachesTheBackend(String path, String body) throws Exception {
    call(HttpMethod.POST, path, example(WRITE + body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aMalformedIdNeverReachesTheBackend() throws Exception {
    call(HttpMethod.GET, "/not-a-route", null)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].pointer").value("/id"));
    call(HttpMethod.POST, "/not-a-route/delete", example(WRITE + "delete/valid/delete.json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].pointer").value("/id"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @ParameterizedTest
  @CsvSource({
    "404, TRADE_ROUTE_NOT_FOUND, TRADE_ROUTE_NOT_FOUND",
    "409, TRADE_ROUTE_SAVED_LIMIT_REACHED, TRADE_ROUTE_SAVED_LIMIT_REACHED",
    "409, TRADE_ROUTE_BASE_NOT_USABLE, TRADE_ROUTE_BASE_NOT_USABLE",
    "403, SCOPE_MISSING, SCOPE_MISSING",
    "409, VERSION_CONFLICT, VERSION_CONFLICT"
  })
  void aRefusalKeepsItsCode(int status, String code, String shown) throws Exception {
    relayed(
        HttpMethod.POST,
        "",
        new ExchangeRelay.Result(status, null, code, "Fixed.", RefusalHints.NONE));

    call(HttpMethod.POST, "", example(CREATE))
        .andExpect(status().is(status))
        .andExpect(jsonPath("$.code").value(shown));
  }

  private void relayed(
      @NotNull HttpMethod method, @NotNull String path, @NotNull ExchangeRelay.Result result) {
    when(relay.forward(eq(method), eq(BACKEND + path), any(), any(), any())).thenReturn(result);
  }

  private @NotNull ResultActions call(
      @NotNull HttpMethod method, @NotNull String path, @Nullable String body) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc, key, TOKEN, method, ROUTE + path, body, "VerseKit/2.1.0");
  }
}
