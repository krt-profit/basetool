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
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import java.util.Objects;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The member's flight through both gates, with the backend relay mocked (REQ-TXCH-018): the read
 * carries an entity tag, a write takes a key and a quota unit.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeTradeFlightRouteTest {

  private static final String TOKEN = "trade-flight-token";
  private static final String BACKEND = "/api/v1/exchange/trade-routes/flight";
  private static final String ROUTE = "/exchange/v1/trade-routes/flight";
  private static final String FLOWN = "5d6e7f80-91a2-4b3c-8d4e-5f6071829304";
  private static final String WRITE = "trade-route-flight-write--";
  private static final String FLIGHT = "trade-route-flight/valid/started.json";
  private static final String PRICES_KEPT = "\"pricesChanged\": false";
  private static final String PRICES_MOVED = "\"pricesChanged\": true";
  private static final Set<String> SCOPES = Set.of("exchange.connect", "exchange.traderoutes.fly");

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
  void theFlightCarriesAnEntityTagOverTheWholeAnswer() throws Exception {
    relayed(HttpMethod.GET, "", ok(example("trade-route-flight/valid/started.json")));

    String tag =
        Objects.requireNonNull(
            call(HttpMethod.GET, "", null)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "private, no-cache"))
                .andExpect(jsonPath("$.id").value(FLOWN))
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG));
    readHolding(tag).andExpect(status().isNotModified()).andExpect(content().string(""));
    relayed(HttpMethod.GET, "", ok(example(FLIGHT).replace(PRICES_KEPT, PRICES_MOVED)));
    readHolding(tag)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pricesChanged").value(true))
        .andExpect(jsonPath("$.routeCounter").value(0));
    relayed(HttpMethod.GET, "", ok(example("trade-route-flight/valid/ticked.json")));
    readHolding(tag)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loadingJobs[0].actualScu").value(110));

    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @Test
  void theHistoryIsRelayed() throws Exception {
    relayed(
        HttpMethod.GET,
        "/history",
        ok(example("trade-route-flight-history/valid/one-withheld.json")));

    call(HttpMethod.GET, "/history", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[1].figuresWithheld").value(true));
  }

  @Test
  void aStartIsCreatedUnderAKeyAndAQuotaUnit() throws Exception {
    relayed(HttpMethod.POST, "", ok(example(FLIGHT)));

    call(HttpMethod.POST, "", example(WRITE + "start/valid/best-route.json"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(FLOWN));

    verify(quotas).countWrite(anyString(), anyString());
    verify(quotas, never()).countTradeRouteJob(anyString(), anyString());
    verify(idempotency).claim(anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "/position, position/valid/next-leg.json, trade-route-flight/valid/started.json",
    "/loading-jobs/8c2f3d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f, tick/valid/less-in-stock.json,"
        + " trade-route-flight/valid/ticked.json",
    "/marks, marks/valid/sold-out.json, trade-route-flight/valid/started.json",
    "/undo, counter/valid/counter.json, trade-route-flight/valid/started.json",
    "/redo, counter/valid/counter.json, trade-route-flight/valid/started.json",
    "/finish, counter/valid/counter.json, trade-route-flight-write--entry/valid/ended.json",
    "/abandon, counter/valid/counter.json, trade-route-flight-write--entry/valid/ended.json",
    "/history/8c2f3d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f/delete, delete/valid/delete.json,"
        + " trade-route-flight-write--entry/valid/ended.json"
  })
  void aWriteIsRelayedToItsRoute(String path, String body, String answer) throws Exception {
    relayed(HttpMethod.POST, path, ok(example(answer)));

    call(HttpMethod.POST, path, example(WRITE + body)).andExpect(status().isOk());

    verify(quotas).countWrite(anyString(), anyString());
    verify(idempotency).claim(anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "'', start/invalid/own-route.json",
    "'', start/invalid/no-start-id.json",
    "/position, position/invalid/no-flight.json",
    "/position, position/invalid/no-step-counter.json",
    "/loading-jobs/8c2f3d4e-5a6b-4c7d-8e9f-0a1b2c3d4e5f, tick/invalid/negative-quantity.json",
    "/marks, marks/invalid/no-counter.json",
    "/marks, marks/invalid/no-flight.json",
    "/undo, counter/invalid/no-flight.json",
    "/redo, counter/invalid/no-flight.json",
    "/finish, counter/invalid/no-flight.json",
    "/abandon, counter/invalid/no-flight.json"
  })
  void aBodyOutsideItsSchemaNeverReachesTheBackend(String path, String body) throws Exception {
    call(HttpMethod.POST, path, example(WRITE + body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aStepRepeatedUnderAnotherKeyReachesTheBackendWithItsCounter() throws Exception {
    ExchangeTestSupport.storeAnswersInMemory(idempotency);
    when(relay.forward(eq(HttpMethod.POST), eq(BACKEND + "/position"), any(), any(), any()))
        .thenReturn(ok(example(FLIGHT)))
        .thenReturn(
            new ExchangeRelay.Result(409, null, "VERSION_CONFLICT", "Fixed.", RefusalHints.NONE));

    moveUnder("first-tap").andExpect(status().isOk());
    moveUnder("first-tap").andExpect(status().isOk());
    moveUnder("second-tap")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));

    verify(relay, times(2))
        .forward(
            eq(HttpMethod.POST),
            eq(BACKEND + "/position"),
            argThat(body -> body.path("stepCounter").isInt()),
            any(),
            any());
  }

  private @NotNull ResultActions moveUnder(@NotNull String idempotencyKey) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        TOKEN,
        HttpMethod.POST,
        ROUTE + "/position",
        example(WRITE + "position/valid/next-leg.json"),
        "VerseKit/2.1.0",
        idempotencyKey);
  }

  @ParameterizedTest
  @CsvSource({
    "/loading-jobs/not-an-id, tick/valid/as-planned.json",
    "/history/not-an-id/delete, delete/valid/delete.json"
  })
  void aMalformedIdNeverReachesTheBackend(String path, String body) throws Exception {
    call(HttpMethod.POST, path, example(WRITE + body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].pointer").value("/id"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @ParameterizedTest
  @CsvSource({
    "404, TRADE_ROUTE_NO_FLIGHT",
    "409, TRADE_ROUTE_FLIGHT_RUNNING",
    "409, TRADE_ROUTE_FLIGHT_START_USED",
    "400, TRADE_ROUTE_TICK_OUT_OF_BOUNDS",
    "403, SCOPE_MISSING",
    "409, VERSION_CONFLICT"
  })
  void aRefusalKeepsItsCode(int status, String code) throws Exception {
    relayed(
        HttpMethod.POST,
        "/abandon",
        new ExchangeRelay.Result(status, null, code, "Fixed.", RefusalHints.NONE));

    call(HttpMethod.POST, "/abandon", example(WRITE + "counter/valid/counter.json"))
        .andExpect(status().is(status))
        .andExpect(jsonPath("$.code").value(code));
  }

  private @NotNull ResultActions readHolding(@NotNull String tag) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        TOKEN,
        HttpMethod.GET,
        ROUTE,
        null,
        "VerseKit/2.1.0",
        null,
        request -> request.header(HttpHeaders.IF_NONE_MATCH, tag));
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
