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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyClass;
import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionDto;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionFinanceTotalsDto;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The tab "Routen" of a mission and who gets it (REQ-TRADE-111, REQ-TRADE-112). */
@SpringBootTest
class MissionRoutesTabRenderTest {

  private static final UUID MISSION = UUID.fromString("00000000-0000-0000-0000-000000000077");
  private static final UUID MEMBER = UUID.fromString("00000000-0000-0000-0000-00000000000b");
  private static final String TAB = "id=\"tab-routes\"";
  private static final String SCRIPT = "/js/traderoute/mission-routes";

  @Autowired private WebApplicationContext context;
  @Autowired private TradeRouteFeatureState featureState;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    switched(true);
    when(backendApiClient.get(eq("/api/v1/missions/{id}"), anyTypeRef(), eq(MISSION)))
        .thenReturn(mission());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/finance-entries/summary"),
            eq(MissionFinanceTotalsDto.class),
            eq(MISSION)))
        .thenReturn(
            new MissionFinanceTotalsDto(BigDecimal.ZERO, BigDecimal.ZERO, 0L, BigDecimal.ZERO, 0L));
    when(backendApiClient.get(
            eq("/api/v1/missions/{id}/finance-entries?size={size}"),
            anyTypeRef(),
            eq(MISSION),
            eq(200)))
        .thenReturn(new PageResponse<>(List.of(), 0, 200, 0, 0, List.of()));
  }

  @Test
  void aMemberGetsTheTabWithItsDialogsAndTheirOwnRoom() throws Exception {
    assertThat(page("KRT_MEMBER", Locale.GERMAN))
        .contains(TAB, "id=\"pane-routes\"", SCRIPT)
        .contains("id=\"krt-map-station\"", "/css/kernel/starmap")
        .contains("data-mission-id=\"" + MISSION + "\"")
        .contains("data-live-sync-topic=\"traderoutes:" + MEMBER + "\"")
        .contains("id=\"mission-route-add-modal\"")
        .contains("id=\"mission-routes-frozen\"", "Die Routen zeigen, was damals geplant war.")
        .contains("id=\"route-save-modal\"", "id=\"route-share-modal\"")
        .contains("id=\"route-rename-modal\"", "id=\"route-unit-modal\"")
        .contains("id=\"route-stop-modal\"", "id=\"route-mark-modal\"")
        .contains("id=\"flight-layer\"", "id=\"flight-entry-modal\"", "krtFlightI18n")
        .contains("data-mission-name=\"Frachtlauf\"")
        .containsOnlyOnce("/css/pages/traderoute/routes")
        .doesNotContain("??");
  }

  @Test
  void theTabSpeaksEnglishAsWell() throws Exception {
    assertThat(page("KRT_MEMBER", Locale.ENGLISH))
        .contains("Routes of the mission", "The routes show what was planned then.")
        .doesNotContain("??");
  }

  @Test
  void aGuestGetsNeitherTheTabNorItsScript() throws Exception {
    assertThat(page("GUEST", Locale.GERMAN)).doesNotContain(TAB).doesNotContain(SCRIPT);
  }

  @Test
  void withTheToolSwitchedOffNobodyGetsTheTab() throws Exception {
    switched(false);

    assertThat(page("KRT_MEMBER", Locale.GERMAN)).doesNotContain(TAB).doesNotContain(SCRIPT);
  }

  private void switched(boolean on) {
    featureState.evict();
    when(backendApiClient.get(eq("/api/v1/trade-routes/state"), anyClass()))
        .thenReturn(new TradeRouteStateResponse(on, 1, 1));
  }

  private String page(String role, Locale locale) throws Exception {
    return mockMvc
        .perform(
            get("/missions/" + MISSION)
                .param("lang", locale.getLanguage())
                .with(
                    oidcLogin()
                        .idToken(token -> token.subject(MEMBER.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_" + role))))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private static MissionDto mission() {
    return new MissionDto(
        MISSION,
        "Frachtlauf",
        null,
        null,
        "ACTIVE",
        null,
        null,
        null,
        null,
        null,
        false,
        Set.of(),
        List.of(),
        List.of(),
        null,
        null,
        Set.of(),
        false,
        false,
        1L,
        1L,
        1L,
        1L,
        0,
        0,
        null,
        null,
        null,
        null,
        0L,
        List.of(),
        0L,
        List.of(),
        0L,
        null,
        null);
  }
}
