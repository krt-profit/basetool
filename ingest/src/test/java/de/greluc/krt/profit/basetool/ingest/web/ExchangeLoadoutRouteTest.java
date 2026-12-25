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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * The loadout feed through both gates, with the backend relay mocked (REQ-LXCH-003): the page is
 * relayed with its cursor, the answer must match the loadout page's schema, and the route needs
 * {@code exchange.loadouts.read}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeLoadoutRouteTest {

  private static final String TOKEN = "loadout-token";
  private static final String LOADOUT_PAGE =
      """
      {"items":[{"loadoutId":"%s","shipId":"%s","name":"Escort","version":0,"slotsVersion":1,
                 "activeVersion":0,"active":false,"shared":false,"dormant":false,
                 "slots":[{"slot":"nose","itemBt":"%s","acquisition":"PLEDGE","status":"FITS"}],
                 "assignments":[]}],
       "removed":[],"nextCursor":"f1.9.0","hasMore":false}
      """
          .formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

  @Autowired private WebApplicationContext context;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService handoffStagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeRelay relay;
  @MockitoBean private ExchangeCatalogTransfers catalogTransfers;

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
                "exchange.connect exchange.loadouts.read exchange.loadouts.notes",
                Instant.now().minusSeconds(30)));
    grant(Set.of("exchange.connect", "exchange.loadouts.read", "exchange.loadouts.notes"));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
  }

  @Test
  void aLoadoutPageIsRelayedWithItsCursorAndPassesTheContract() throws Exception {
    when(relay.forward(
            eq(HttpMethod.GET),
            eq("/api/v1/exchange/me/loadouts?cursor=f1.8.0&limit=10"),
            isNull(),
            any(),
            any()))
        .thenReturn(ok(LOADOUT_PAGE));

    call("/exchange/v1/me/loadouts?cursor=f1.8.0&limit=10")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].slots[0].status").value("FITS"))
        .andExpect(jsonPath("$.items[0].name").value("Escort"));
  }

  @Test
  void aLoadoutCarryingANoteTextBreaksTheContract() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(
            ok(
                LOADOUT_PAGE.replace(
                    "\"assignments\":[]", "\"assignments\":[],\"note\":\"private\"")));

    call("/exchange/v1/me/loadouts")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void aLoadoutOfNoShipBreaksTheContract() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any()))
        .thenReturn(ok(LOADOUT_PAGE.replace("\"shipId\"", "\"externalId\"")));

    call("/exchange/v1/me/loadouts")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.code").value(ExchangeRelay.RELAY_FAILED));
  }

  @Test
  void aResolvedLoadoutIsRelayedAndPassesTheContract() throws Exception {
    UUID id = UUID.randomUUID();
    when(relay.forward(
            eq(HttpMethod.GET),
            eq("/api/v1/exchange/me/loadouts/" + id + "/resolved"),
            isNull(),
            any(),
            any()))
        .thenReturn(
            ok(
                """
                {"loadoutId":"%s","shipId":"s-1","version":0,"slotsVersion":1,"activeVersion":0,
                 "slots":[{"slot":"nose","slotKind":"WEAPON_GUN","positions":["NOSE"],"fixed":false,
                           "settable":true,"unknownPart":false,"memberSet":false}],
                 "weaponGroups":[{"firedBy":"PILOT","slots":["nose"]}]}
                """
                    .formatted(id)));

    call("/exchange/v1/me/loadouts/" + id + "/resolved")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weaponGroups[0].slots[0]").value("nose"));
  }

  @Test
  void aMalformedLoadoutIdIsRefusedBeforeTheRelay() throws Exception {
    for (String view : List.of("resolved", "notes")) {
      call("/exchange/v1/me/loadouts/not-an-id/" + view)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.errors[0].pointer").value("/id"));
    }

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theLoadoutFeedNeedsTheLoadoutsReadCapability() throws Exception {
    grant(Set.of("exchange.connect"));

    call("/exchange/v1/me/loadouts").andExpect(status().isForbidden());

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void theNotesNeedTheirOwnCapability() throws Exception {
    grant(Set.of("exchange.connect", "exchange.loadouts.read"));

    call("/exchange/v1/me/loadouts/" + UUID.randomUUID() + "/notes")
        .andExpect(status().isForbidden());

    verify(relay, never()).forward(any(), anyString(), any(), any(), any());
  }

  @Test
  void aLimitOutsideTheContractIsRefused() throws Exception {
    call("/exchange/v1/me/loadouts?limit=101")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].pointer").value("/limit"));
  }

  /**
   * Sets what the registry grants the client.
   *
   * @param capabilities the granted capabilities
   */
  private void grant(@NotNull Set<String> capabilities) {
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithLimits(capabilities, "2.0.0", 120));
  }

  /**
   * Calls a route with a fresh DPoP proof.
   *
   * @param path the path and query
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions call(@NotNull String path) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc, key, TOKEN, HttpMethod.GET, path, null, "VerseKit/2.1.0");
  }
}
