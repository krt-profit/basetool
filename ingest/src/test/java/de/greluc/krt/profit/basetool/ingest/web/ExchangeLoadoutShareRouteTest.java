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

import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.ok;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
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
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.relay.RefusalHints;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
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
 * The share routes through both gates, with the backend relay mocked (REQ-LXCH-009): a code travels
 * in bodies only, and no stored answer holds one.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeLoadoutShareRouteTest {

  private static final String TOKEN = "share-token";
  private static final String BACKEND = "/api/v1/exchange";
  private static final String GATEWAY = "/exchange/v1";
  private static final String CODE = "K7M2PQ9XWB";
  private static final String OPEN = "/share-codes/open";
  private static final String TAKE_OVER = "/me/loadouts/take-over";
  private static final String KEY = "take-over-key-1";

  @Autowired private WebApplicationContext context;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService stagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeQuotas quotas;
  @MockitoBean private ExchangeIdempotency idempotency;
  @MockitoBean private ExchangeBudget budget;
  @MockitoBean private ExchangeRelay relay;

  private final String loadout = UUID.randomUUID().toString();

  private MockMvc mockMvc;
  private ECKey key;

  @BeforeEach
  void setUp() throws Exception {
    when(quotas.countWrite(anyString(), anyString()))
        .thenReturn(new ExchangeQuotas.Counted("ingest:xch:quota:test", 1L));
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    key = ExchangeTestSupport.newKey();
    String scopes =
        "exchange.connect exchange.loadouts.read exchange.loadouts.write exchange.loadouts.share";
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                UUID.randomUUID().toString(),
                scopes,
                Instant.now().minusSeconds(30)));
    grant(Set.of(scopes.split(" ")));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
    when(idempotency.claim(anyString())).thenReturn(Optional.of("claim-token"));
    when(budget.reserve(anyString(), anyString(), anyString(), anyLong(), any())).thenReturn(true);
    when(budget.settle(
            anyString(), anyString(), anyString(), anyLong(), anyString(), anyLong(), any()))
        .thenReturn(true);
  }

  @Test
  void aShareAnswersTheCode_andItsAnswerIsNeverKept() throws Exception {
    when(relay.forward(eq(HttpMethod.POST), eq(BACKEND + sharePath()), isNull(), any(), any()))
        .thenReturn(ok("{\"loadoutId\":\"%s\",\"shareCode\":\"%s\"}".formatted(loadout, CODE)));

    post(sharePath(), "{}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shareCode").value(CODE));

    verify(idempotency, never()).store(anyString(), any());
  }

  @Test
  void anEndedShareAnswersNoCode_andIsKeptForReplay() throws Exception {
    when(relay.forward(
            eq(HttpMethod.POST), eq(BACKEND + sharePath() + "/end"), isNull(), any(), any()))
        .thenReturn(ok("{\"loadoutId\":\"%s\"}".formatted(loadout)));

    post(sharePath() + "/end", "{}").andExpect(status().isOk());

    verify(idempotency).store(anyString(), any());
  }

  @Test
  void anOpenedCodeIsARead_thatNeitherStoresNorCountsAWrite() throws Exception {
    when(relay.forward(eq(HttpMethod.POST), eq(BACKEND + OPEN), any(), any(), any()))
        .thenReturn(ok("{\"kind\":\"ROUTE\"}"));

    post(OPEN, "{\"code\":\"k7m2p-q9xwb\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kind").value("ROUTE"));

    verify(idempotency, never()).store(anyString(), any());
    verify(quotas, never()).countWrite(anyString(), anyString());
  }

  @Test
  void theSpentLookups_tellWhenToAskAgain() throws Exception {
    when(relay.forward(eq(HttpMethod.POST), eq(BACKEND + OPEN), any(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                429, null, "RATE_LIMITED", "Spent.", new RefusalHints("17", null, List.of())));

    post(OPEN, "{\"code\":\"" + CODE + "\"}")
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "17"));
  }

  @Test
  void aTakeOver_carriesTheClientsKeyToTheBackend() throws Exception {
    when(relay.forward(
            eq(HttpMethod.POST), eq(BACKEND + TAKE_OVER), any(), any(), any(), anyString()))
        .thenReturn(copy(loadout, "Escort"));

    post(TAKE_OVER, "{\"code\":\"K\",\"shipId\":\"a\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loadoutId").value(loadout));
  }

  @Test
  void aRepeatedTakeOver_answersTheNewCopy_onceTheFirstWasUndone() throws Exception {
    String second = UUID.randomUUID().toString();
    theBackendAnswersInTurn(copy(loadout, "Escort"), copy(second, "Escort"));

    takeOverUnderTheKey().andExpect(jsonPath("$.loadoutId").value(loadout));
    takeOverUnderTheKey().andExpect(jsonPath("$.loadoutId").value(second));
  }

  @Test
  void aRepeatedTakeOver_answersTheNameTheCopyHasNow() throws Exception {
    theBackendAnswersInTurn(copy(loadout, "Escort"), copy(loadout, "Renamed"));

    takeOverUnderTheKey().andExpect(jsonPath("$.name").value("Escort"));
    takeOverUnderTheKey().andExpect(jsonPath("$.name").value("Renamed"));
  }

  @Test
  void aTakeOverBesideTheOwnersSave_worksTheSecondTimeUnderTheSameKey() throws Exception {
    theBackendAnswersInTurn(
        new ExchangeRelay.Result(409, null, "VERSION_CONFLICT", "Saved meanwhile."),
        copy(loadout, "Escort"));

    takeOverUnderTheKey()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
    takeOverUnderTheKey()
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loadoutId").value(loadout));
  }

  @Test
  void aTakeOverOntoNoShipOrTwo_isRefusedBeforeItSpendsALookup() throws Exception {
    for (String body :
        List.of(
            "{\"code\":\"K\"}",
            "{\"code\":\"K\",\"shipId\":\"a\",\"loanerId\":\"b\"}",
            "{\"shipId\":\"a\"}")) {
      post(TAKE_OVER, body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));
    }

    neverRelayed();
  }

  @Test
  void aMalformedLoadoutId_isRefusedBeforeTheRelay() throws Exception {
    for (String path :
        List.of("/me/loadouts/not-an-id/share", "/me/loadouts/not-an-id/share/end")) {
      post(path, "{}")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.errors[0].pointer").value("/id"));
    }

    neverRelayed();
  }

  @Test
  void eachRouteNeedsItsOwnCapability() throws Exception {
    grant(Set.of("exchange.connect", "exchange.loadouts.read"));
    post(sharePath(), "{}").andExpect(status().isForbidden());
    post(sharePath() + "/end", "{}").andExpect(status().isForbidden());
    post(TAKE_OVER, "{\"code\":\"K\",\"shipId\":\"a\"}").andExpect(status().isForbidden());
    grant(Set.of("exchange.connect", "exchange.loadouts.share"));
    post(OPEN, "{\"code\":\"K\"}").andExpect(status().isForbidden());

    neverRelayed();
  }

  private @NotNull String sharePath() {
    return "/me/loadouts/" + loadout + "/share";
  }

  private static @NotNull ExchangeRelay.Result copy(@NotNull String id, @NotNull String name) {
    return ok(
        "{\"loadoutId\":\"%s\",\"name\":\"%s\",\"version\":0,\"slotsVersion\":0}"
            .formatted(id, name));
  }

  private void theBackendAnswersInTurn(
      @NotNull ExchangeRelay.Result first, @NotNull ExchangeRelay.Result second) {
    Map<String, ExchangeIdempotency.Stored> kept = new HashMap<>();
    when(idempotency.find(anyString()))
        .thenAnswer(call -> Optional.ofNullable(kept.get(call.<String>getArgument(0))));
    doAnswer(call -> kept.put(call.getArgument(0), call.getArgument(1)))
        .when(idempotency)
        .store(anyString(), any());
    when(relay.forward(eq(HttpMethod.POST), eq(BACKEND + TAKE_OVER), any(), any(), any(), eq(KEY)))
        .thenReturn(first, second);
  }

  private @NotNull ResultActions takeOverUnderTheKey() throws Exception {
    return ExchangeTestSupport.call(
        mockMvc,
        key,
        TOKEN,
        HttpMethod.POST,
        GATEWAY + TAKE_OVER,
        "{\"code\":\"K\",\"shipId\":\"a\"}",
        "VerseKit/2.1.0",
        KEY);
  }

  private void neverRelayed() {
    verifyNoInteractions(relay);
  }

  private void grant(@NotNull Set<String> capabilities) {
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithLimits(capabilities, "2.0.0", 120));
  }

  private @NotNull ResultActions post(@NotNull String path, @NotNull String json) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc, key, TOKEN, HttpMethod.POST, GATEWAY + path, json, "VerseKit/2.1.0");
  }
}
