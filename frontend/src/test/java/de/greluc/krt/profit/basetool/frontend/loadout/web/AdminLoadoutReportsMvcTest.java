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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.GUN;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.LOADOUT;
import static de.greluc.krt.profit.basetool.frontend.loadout.web.LoadoutPageFixtures.SHIP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutReportOutcome;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutReportsCloseRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportMemberDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedPart;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedSetup;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedShareDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedValue;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedValueDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharingBanDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueReportDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueReportsCloseRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.WeaponAssignment;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The admin page „Loadout-Meldungen" and its writes (REQ-LOADOUT-043, REQ-LCALC-010). */
@SpringBootTest
class AdminLoadoutReportsMvcTest {

  private static final String PAGE = "/admin/loadout-reports";
  private static final String SHARES = "/api/v1/loadouts/reported-shares";
  private static final String VALUES = "/api/v1/loadouts/reported-values";
  private static final String BANS = "/api/v1/loadouts/sharing-bans";
  private static final UUID MEMBER = UUID.fromString("10ad0000-0000-4000-8000-000000000005");
  private static final Instant AT = Instant.parse("2026-12-20T18:00:00Z");
  private static final ReportMemberDto MOTH = new ReportMemberDto(MEMBER, "Moth");
  private static final ReportedValue SHIELD =
      new ReportedValue(SHIP, LoadoutValueKind.SHIELD_CAPACITY, "4.8.0-live.1", 2);

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void theFirstTab_showsTheReportedNameBesideTodaysOne() throws Exception {
    lists(
        SHARES,
        new ReportedShareDto(
            LOADOUT, "Alter Name", "Neuer Name", "Avenger", MOTH, null, "Böse", AT, 3, true));

    assertThat(render(get(PAGE)))
        .contains("<h1>Loadout-Meldungen</h1>")
        .contains("Alter Name")
        .contains("heißt jetzt „Neuer Name“")
        .contains("Böse")
        .contains("Gelöschtes Konto")
        .contains("2 weitere")
        .contains("data-open-reports=\"3\"")
        .contains("data-testid=\"member-share-end\"")
        .contains("data-live-sync-topic=\"loadout-admin\"");
  }

  @Test
  void anEndedShare_cannotBeEndedAgain() throws Exception {
    lists(
        SHARES,
        new ReportedShareDto(LOADOUT, "Eskorte", null, "Avenger", MOTH, MOTH, null, AT, 1, false));

    assertThat(render(get(PAGE)))
        .contains("inzwischen gelöscht")
        .contains("Ohne Begründung")
        .doesNotContain("data-testid=\"member-share-end\"");
  }

  @Test
  void theSecondTab_namesTheValueAndLeadsToItsReports() throws Exception {
    lists(VALUES, new ReportedValueDto(SHIELD, "Avenger", 3, AT));
    lists(
        VALUES + "/reports",
        new ValueReportDto(
            UUID.randomUUID(),
            MOTH,
            7260,
            6900,
            "Mit zwei Schilden",
            new ReportedSetup(
                List.of(new ReportedPart("shield_1", GUN.itemId(), "FR-66", List.of())),
                Map.of(
                    "turret_top", WeaponAssignment.OWN_GROUP, "gun_nose", WeaponAssignment.PILOT)),
            AT));

    assertThat(render(get(PAGE).param("tab", "values")))
        .contains("Schildkapazität")
        .contains("Avenger · Build 4.8.0-live.1 · Formelversion 2")
        .contains("data-value=\"SHIELD_CAPACITY\"");
    assertThat(
            render(
                get(PAGE + "/values")
                    .param("shipTypeId", SHIP.toString())
                    .param("value", "SHIELD_CAPACITY")
                    .param("buildVersion", "4.8.0-live.1")
                    .param("formulaVersion", "2")))
        .contains("Moth")
        .contains("FR-66")
        .containsPattern(
            "(?s)Wer schießt\\? Pilot</span>\\s*<code class=\"lo-path\">gun_nose<"
                + ".*Wer schießt\\? Eigene Gruppe</span>\\s*<code class=\"lo-path\">turret_top<")
        .contains("Mit zwei Schilden")
        .doesNotContain("<h1>");
  }

  @Test
  void theThirdTab_listsTheBansAndOffersANewOne() throws Exception {
    lists(BANS, new SharingBanDto(MEMBER, "Moth", AT));

    assertThat(render(get(PAGE).param("tab", "bans").param("fragment", "panel")))
        .contains("data-testid=\"loadout-sharing-lift\"")
        .contains("data-krt-combobox=\"remote-users\"")
        .doesNotContain("<h1>");
  }

  @Test
  void aListThatCannotBeRead_saysSo() throws Exception {
    when(backendApiClient.get(
            startsWith(SHARES), AdminLoadoutReportsMvcTest.<ReportedShareDto>pageType(), eq(0)))
        .thenThrow(new BackendServiceException("backend down", null, 503));

    assertThat(render(get(PAGE)))
        .contains("data-testid=\"loadout-reports-error\"")
        .contains("data-testid=\"loadout-reports-tabs\"");
  }

  @Test
  void everyWrite_isRelayedToItsEndpoint() throws Exception {
    send(
            post(PAGE + "/shares/" + LOADOUT + "/close"),
            "{\"outcome\":\"REJECTED\",\"openReports\":3}")
        .andExpect(status().isNoContent());
    send(delete(PAGE + "/shares/" + LOADOUT), "").andExpect(status().isNoContent());
    send(
            post(PAGE + "/values/close"),
            "{\"reported\":{\"shipTypeId\":\""
                + SHIP
                + "\",\"value\":\"SHIELD_CAPACITY\",\"buildVersion\":\"4.8.0-live.1\","
                + "\"formulaVersion\":2},\"outcome\":\"CONFIRMED\",\"openReports\":3}")
        .andExpect(status().isNoContent());
    send(put(PAGE + "/bans/" + MEMBER), "").andExpect(status().isNoContent());
    send(delete(PAGE + "/bans/" + MEMBER), "").andExpect(status().isNoContent());

    verify(backendApiClient)
        .post(
            SHARES + "/{loadoutId}/close",
            new LoadoutReportsCloseRequest(LoadoutReportOutcome.REJECTED, 3),
            Void.class,
            LOADOUT);
    verify(backendApiClient).delete(SHARES + "/{loadoutId}/share", Void.class, LOADOUT);
    verify(backendApiClient)
        .post(
            VALUES + "/close",
            new ValueReportsCloseRequest(SHIELD, LoadoutReportOutcome.CONFIRMED, 3),
            Void.class);
    verify(backendApiClient).put(BANS + "/{memberId}", null, Void.class, MEMBER);
    verify(backendApiClient).delete(BANS + "/{memberId}", Void.class, MEMBER);
  }

  @Test
  void aNumberThatChanged_comesBackAsTheBackendsConflict() throws Exception {
    when(backendApiClient.post(
            eq(SHARES + "/{loadoutId}/close"), any(), eq(Void.class), eq(LOADOUT)))
        .thenThrow(
            new BackendServiceException(
                "refused", null, 409, "OPTIMISTIC_LOCK", null, List.of(), "Neue Meldung."));

    send(
            post(PAGE + "/shares/" + LOADOUT + "/close"),
            "{\"outcome\":\"REJECTED\",\"openReports\":3}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  void aMember_reachesNeitherThePageNorAWrite() throws Exception {
    mockMvc.perform(get(PAGE).with(viewer("ROLE_USER"))).andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(PAGE + "/bans/" + MEMBER)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(viewer("ROLE_USER"))
                .with(csrf()))
        .andExpect(status().isForbidden());
    assertThat(mockingDetails(backendApiClient).getInvocations())
        .noneMatch(call -> call.toString().contains("/api/v1/loadouts"));
  }

  private static <T> ParameterizedTypeReference<PageResponse<T>> pageType() {
    return any();
  }

  @SafeVarargs
  private <T> void lists(String path, T... rows) {
    PageResponse<T> page = new PageResponse<>(List.of(rows), 0, 50, rows.length, 1, List.of());
    when(backendApiClient.get(
            eq(path + "?page={page}"), AdminLoadoutReportsMvcTest.<T>pageType(), eq(0)))
        .thenReturn(page);
    when(backendApiClient.get(
            startsWith(path + "?shipTypeId"),
            AdminLoadoutReportsMvcTest.<T>pageType(),
            any(),
            any(),
            any(),
            any()))
        .thenReturn(page);
  }

  private String render(MockHttpServletRequestBuilder request) throws Exception {
    String html =
        mockMvc
            .perform(request.with(viewer("ROLE_ADMIN")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).doesNotContain("??");
    return html;
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
    return mockMvc.perform(
        request
            .header("X-Requested-With", "XMLHttpRequest")
            .with(viewer("ROLE_ADMIN"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static RequestPostProcessor viewer(String role) {
    return oidcLogin().authorities(new SimpleGrantedAuthority(role));
  }
}
