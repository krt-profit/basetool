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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeUnavailableException;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.relay.RefusalHints;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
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
import tools.jackson.databind.JsonNode;

/**
 * The job routes of the trade routes through both gates, with the backend relay mocked: a start is
 * counted against the daily cap and answered with its {@code Location} (REQ-TXCH-009), a running
 * job paces its poll (REQ-TXCH-011) and a refusal keeps its code, pointer and wait (REQ-TXCH-021).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeTradeRouteJobRouteTest {

  private static final String TOKEN = "trade-route-job-token";
  private static final String BACKEND = "/api/v1/exchange/trade-routes/jobs";
  private static final String ROUTE = "/exchange/v1/trade-routes/jobs";
  private static final String JOB = "7b1e2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d";
  private static final String QUEUED = "trade-route-job/valid/queued.json";
  private static final String COMPLETED = "trade-route-job/valid/completed.json";
  private static final String SHIP_LIST = "trade-route-request/valid/ship-list-only.json";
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
    when(quotas.countTradeRouteJob(anyString(), anyString())).thenReturn(1L);
    when(quotas.secondsUntilTomorrow()).thenReturn(4321L);
  }

  @Test
  void aStartIsAcceptedUnderItsLocationWithoutAWriteQuotaOrKey() throws Exception {
    relayed(HttpMethod.POST, "/search", ok(example(QUEUED)));

    call(HttpMethod.POST, "/search", example(SHIP_LIST))
        .andExpect(status().isAccepted())
        .andExpect(header().string(HttpHeaders.LOCATION, ROUTE + "/" + JOB))
        .andExpect(jsonPath("$.status").value("QUEUED"));

    verify(quotas).countTradeRouteJob(anyString(), anyString());
    verify(quotas, never()).countWrite(anyString(), anyString());
    verify(idempotency, never()).claim(anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "/open-saved, trade-route-open--saved/valid/other-ships.json",
    "/open-shared, trade-route-open--shared/valid/typed-code.json",
    "/replan, trade-route-step--replan/valid/taken.json",
    "/optimise, trade-route-step--optimise/valid/pinned.json",
    "/candidates, trade-route-step--candidates/valid/build-start.json",
    "/alternatives, trade-route-step--alternatives/valid/first-stop.json"
  })
  void everyStartIsAcceptedAndCounted(String start, String body) throws Exception {
    relayed(HttpMethod.POST, start, ok(example("trade-route-job/valid/opened.json")));

    call(HttpMethod.POST, start, example(body))
        .andExpect(status().isAccepted())
        .andExpect(header().string(HttpHeaders.LOCATION, ROUTE + "/" + JOB))
        .andExpect(jsonPath("$.kind").value("REPLAN"));

    verify(quotas).countTradeRouteJob(anyString(), anyString());
    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @ParameterizedTest
  @CsvSource({
    "/open-saved, trade-route-open--saved/invalid/own-stops.json",
    "/open-shared, trade-route-open--shared/invalid/no-code.json",
    "/replan, trade-route-step--replan/invalid/own-plan.json",
    "/replan, trade-route-step--replan/invalid/neither-base-nor-request.json",
    "/optimise, trade-route-step--optimise/invalid/no-base.json",
    "/candidates, trade-route-step--candidates/invalid/no-position.json",
    "/alternatives, trade-route-step--alternatives/invalid/no-stop.json"
  })
  void aStartWithAPlanOrAGapNeverReachesTheBasetool(String start, String body) throws Exception {
    call(HttpMethod.POST, start, example(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verifyNoInteractions(relay);
  }

  @ParameterizedTest
  @CsvSource({
    "/search, 4.0000000000000000001",
    "/search, 1e-500",
    "/search, 1e100000000",
    "/search, 1e-100000000",
    "/search, 4.5",
    "/search, null",
    "/replan, 4.0000000000000000001",
    "/optimise, 1e-500",
    "/candidates, 25.000000000000000001",
    "/alternatives, -1e-500"
  })
  void aMarginMustBeWholeBeforeTreeBinding(String start, String token) throws Exception {
    relayed(HttpMethod.POST, start, ok(example(QUEUED)));

    call(HttpMethod.POST, start, withMargin(start, token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"))
        .andExpect(jsonPath("$.errors[0].pointer").value(marginPointer(start)));

    verifyNoInteractions(relay);
  }

  @ParameterizedTest
  @CsvSource({
    "/search, 5.0, 5",
    "/replan, 2.5e1, 25",
    "/optimise, 0, 0",
    "/candidates, 5.0, 5",
    "/alternatives, 25, 25"
  })
  void wholeMarginsReachTheBackend(String start, String token, int expected) throws Exception {
    relayed(HttpMethod.POST, start, ok(example(QUEUED)));

    call(HttpMethod.POST, start, withMargin(start, token)).andExpect(status().isAccepted());

    assertThat(relayedBody(start).at(marginPointer(start)).decimalValue())
        .isEqualByComparingTo(Integer.toString(expected));
  }

  @Test
  void aSearchKeepsOrdinaryDecimalFieldsAndIgnoresAnUnrelatedNestedMargin() throws Exception {
    relayed(HttpMethod.POST, "/search", ok(example(QUEUED)));
    String body =
        """
        {"ships":[{"shipType":{"uexId":18}}],"offers":{"maxDanger":3.5},
         "request":{"safetyMarginPercent":1e-500},"extra":{"deep":{"safetyMarginPercent":1e-500}}}
        """;

    call(HttpMethod.POST, "/search", body).andExpect(status().isAccepted());

    JsonNode danger = relayedBody("/search").at("/offers/maxDanger");
    assertThat(danger.isDouble()).isTrue();
    assertThat(danger.doubleValue()).isEqualTo(3.5);
  }

  private @NotNull JsonNode relayedBody(@NotNull String start) {
    ArgumentCaptor<JsonNode> body = ArgumentCaptor.forClass(JsonNode.class);
    verify(relay).forward(eq(HttpMethod.POST), eq(BACKEND + start), body.capture(), any(), any());
    return body.getValue();
  }

  private static @NotNull String withMargin(@NotNull String start, @NotNull String token) {
    String request =
        """
        {"ships":[{"shipType":{"uexId":18}}],"safetyMarginPercent":%s}
        """
            .formatted(token);
    if (start.equals("/search")) {
      return request;
    }
    String field =
        switch (start) {
          case "/candidates" -> ",\"position\":1";
          case "/alternatives" -> ",\"stop\":0";
          default -> "";
        };
    return """
    {"base":{"jobId":"%s","routeIndex":0},"request":%s%s}
    """
        .formatted(JOB, request, field);
  }

  private static @NotNull String marginPointer(@NotNull String start) {
    return start.equals("/search") ? "/safetyMarginPercent" : "/request/safetyMarginPercent";
  }

  @Test
  void aSpentBudgetOfTheBasetoolKeepsItsWait() throws Exception {
    relayed(
        HttpMethod.POST,
        "/open-shared",
        new ExchangeRelay.Result(
            429, null, "RATE_LIMITED", "Fixed.", new RefusalHints("41", null, List.of())));

    call(HttpMethod.POST, "/open-shared", example("trade-route-open--shared/valid/typed-code.json"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "41"))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
  }

  @Test
  void theStartBeyondTheDailyCapWaitsUntilTheNextUtcDay() throws Exception {
    relayed(HttpMethod.POST, "/search", ok(example(QUEUED)));
    when(quotas.countTradeRouteJob(anyString(), anyString())).thenReturn(300L).thenReturn(301L);

    call(HttpMethod.POST, "/search", example(SHIP_LIST)).andExpect(status().isAccepted());
    call(HttpMethod.POST, "/search", example(SHIP_LIST))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "4321"))
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_DAILY_CAP"));

    verify(relay, times(1)).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aStartThatCannotBeCountedIsRefused() throws Exception {
    when(quotas.countTradeRouteJob(anyString(), anyString()))
        .thenThrow(new ExchangeUnavailableException("down", null));

    call(HttpMethod.POST, "/search", example(SHIP_LIST))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void onlyAnUnfinishedJobAsksForAnotherPoll() throws Exception {
    relayed(HttpMethod.GET, "/" + JOB, ok(example(QUEUED)));
    call(HttpMethod.GET, "/" + JOB, null)
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "2"));

    relayed(HttpMethod.GET, "/" + JOB, ok(example(COMPLETED)));
    call(HttpMethod.GET, "/" + JOB, null)
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.result.routes[0].profit").value(88000));

    verify(quotas, never()).countTradeRouteJob(anyString(), anyString());
  }

  @Test
  void aStopTakesNoBodyAndCountsAgainstNoCap() throws Exception {
    relayed(HttpMethod.POST, "/" + JOB + "/stop", ok(example(COMPLETED)));

    call(HttpMethod.POST, "/" + JOB + "/stop", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETED"));

    verify(quotas, never()).countTradeRouteJob(anyString(), anyString());
    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @Test
  void aBodyOutsideTheSchemaAndAMalformedIdNeverReachTheBackend() throws Exception {
    for (String fixture : List.of("no-ship", "terminal-by-name", "both-ids")) {
      call(HttpMethod.POST, "/search", example("trade-route-request/invalid/" + fixture + ".json"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));
    }
    call(HttpMethod.GET, "/not-a-job", null)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].pointer").value("/id"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aRefusalKeepsItsPointerItsSystemsAndItsWait() throws Exception {
    refused(
        400,
        "TRADE_ROUTE_UNKNOWN_REFERENCE",
        new RefusalHints(null, "/forcedTerminals/3", List.of()));
    call(HttpMethod.POST, "/search", example(SHIP_LIST))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("TRADE_ROUTE_UNKNOWN_REFERENCE"))
        .andExpect(jsonPath("$.errors[0].pointer").value("/forcedTerminals/3"));

    refused(400, "TRADE_ROUTE_SYSTEM_UNREACHABLE", new RefusalHints(null, null, List.of("Nyx")));
    call(HttpMethod.POST, "/search", example(SHIP_LIST))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.starSystems[0]").value("Nyx"));

    refused(503, "TRADE_ROUTE_SEARCH_BUSY", new RefusalHints("7", null, List.of()));
    call(HttpMethod.POST, "/search", example(SHIP_LIST))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "7"));
  }

  private void refused(int status, @NotNull String code, @NotNull RefusalHints hints) {
    relayed(
        HttpMethod.POST, "/search", new ExchangeRelay.Result(status, null, code, "Fixed.", hints));
  }

  private void relayed(
      @NotNull HttpMethod method, @NotNull String path, @NotNull ExchangeRelay.Result result) {
    when(relay.forward(eq(method), eq(BACKEND + path), any(), any(), any())).thenReturn(result);
  }

  private @NotNull ResultActions call(
      @NotNull HttpMethod method, @NotNull String path, @Nullable String body) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc, key, TOKEN, method, ROUTE + path, body, "VerseKit/2.1.0", null);
  }
}
