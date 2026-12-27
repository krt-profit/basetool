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
 * The stop ratings through both gates, with the backend relay mocked (REQ-TXCH-017): a report takes
 * a key and a quota unit and carries nothing but the observation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeStopRatingRouteTest {

  private static final String TOKEN = "stop-rating-token";
  private static final String BACKEND = "/api/v1/exchange/trade-routes/stop-ratings";
  private static final String ROUTE = "/exchange/v1/trade-routes/stop-ratings";
  private static final String ID = "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d";
  private static final String WRITE = "stop-rating-write--";
  private static final Set<String> SCOPES =
      Set.of("exchange.connect", "exchange.stopratings.read", "exchange.stopratings.write");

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
  void theReadsAnswerTheAggregatesAndTheOwnReports() throws Exception {
    relayed(HttpMethod.GET, "", ok(example("stop-ratings/valid/rated.json")));
    relayed(HttpMethod.GET, "/mine", ok(example("stop-rating-reports/valid/two.json")));

    call(HttpMethod.GET, "", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.places[0].danger.members").value(7));
    call(HttpMethod.GET, "/mine", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(2));

    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "/reports, report/valid/stock.json, reported/valid/stock.json",
    "/reports/7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/delete, delete/valid/empty.json,"
        + " deleted/valid/deleted.json"
  })
  void aWriteTakesAKeyAndAQuotaUnit(String path, String body, String answer) throws Exception {
    relayed(HttpMethod.POST, path, ok(example(WRITE + answer)));

    call(HttpMethod.POST, path, example(WRITE + body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(ID));

    verify(quotas).countWrite(anyString(), anyString());
    verify(idempotency).claim(anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "/reports, report/invalid/no-commodity.json",
    "/reports, report/invalid/surplus-commodity.json",
    "/reports, report/invalid/no-step.json",
    "/reports, report/invalid/free-text.json",
    "/reports/7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d/delete, delete/invalid/surplus.json",
    "/reports/not-a-report/delete, delete/valid/empty.json"
  })
  void aMalformedWriteNeverReachesTheBackend(String path, String body) throws Exception {
    call(HttpMethod.POST, path, example(WRITE + body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @ParameterizedTest
  @CsvSource({"404, NOT_FOUND", "429, RATE_LIMITED", "400, TRADE_ROUTE_UNKNOWN_REFERENCE"})
  void aRefusalKeepsItsCode(int status, String code) throws Exception {
    relayed(
        HttpMethod.POST,
        "/reports",
        new ExchangeRelay.Result(status, null, code, "Fixed.", RefusalHints.NONE));

    call(HttpMethod.POST, "/reports", example(WRITE + "report/valid/stock.json"))
        .andExpect(status().is(status))
        .andExpect(jsonPath("$.code").value(code));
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
