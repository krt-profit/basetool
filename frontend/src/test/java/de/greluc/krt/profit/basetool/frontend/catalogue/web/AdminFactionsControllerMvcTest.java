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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.FactionLinkAdminDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.FactionUexLinkRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.UexFactionOptionDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The admin factions page over MVC (REQ-P4K-110): the page shell for an admin, the faction list
 * relayed with its filters, the UEX faction search, and the link change relayed to the backend with
 * a stale link passed through as {@code 409}.
 */
@SpringBootTest
class AdminFactionsControllerMvcTest {

  private static final String BASE = "/api/v1/catalog/admin/factions";
  private static final UUID FACTION = UUID.fromString("00000000-0000-4000-8000-0000000000e1");
  private static final UUID UEX_FACTION = UUID.fromString("00000000-0000-4000-8000-0000000000e2");

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /**
   * The Bounty Hunters Guild faction reputation.
   *
   * @param uexFactionId the linked UEX faction, or {@code null}
   * @param manual whether the link is manual
   * @return the faction reputation
   */
  private static @NotNull FactionLinkAdminDto guild(@Nullable UUID uexFactionId, boolean manual) {
    return new FactionLinkAdminDto(
        FACTION,
        "FactionReputation_BountyHuntersGuild",
        "Bounty Hunters Guild",
        "Kopfgeldjägergilde",
        true,
        uexFactionId,
        uexFactionId == null ? null : "Bounty Hunters Guild",
        manual,
        false);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePage_carriesTheListTheDialogAndTheScript() throws Exception {
    String html =
        mockMvc
            .perform(get("/admin/factions").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(
            "id=\"factions-rows\"",
            "id=\"factions-pager\"",
            "id=\"factions-unlinked\"",
            "id=\"factions-link-modal\"",
            "/js/catalogue/factions.js",
            "window.krtFactionsI18n",
            "gesetzestreu",
            "</html>");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMember_isRefused() throws Exception {
    mockMvc.perform(get("/admin/factions")).andExpect(status().isForbidden());
    mockMvc.perform(get("/admin/factions/entries")).andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theFactionList_relaysOnlyTheFiltersGiven() throws Exception {
    PageResponse<FactionLinkAdminDto> page =
        new PageResponse<>(List.of(guild(null, false)), 0, 25, 1, 1, List.of());
    when(backendApiClient.get(
            eq(BASE + "?page={page}&size={size}&unlinkedOnly={unlinkedOnly}"),
            anyTypeRef(),
            eq(0),
            eq(25),
            eq(false)))
        .thenReturn(page);
    when(backendApiClient.get(
            eq(BASE + "?page={page}&size={size}&unlinkedOnly={unlinkedOnly}&query={query}"),
            anyTypeRef(),
            eq(1),
            eq(25),
            eq(true),
            eq("Guild")))
        .thenReturn(page);

    mockMvc
        .perform(get("/admin/factions/entries").param("query", " "))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].className").value("FactionReputation_BountyHuntersGuild"))
        .andExpect(jsonPath("$.content[0].lawful").value(true));
    mockMvc
        .perform(
            get("/admin/factions/entries")
                .param("query", " Guild ")
                .param("unlinkedOnly", "true")
                .param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].name").value("Bounty Hunters Guild"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theUexFactionSearch_relaysTheFragment_andABlankOneAsksNothing() throws Exception {
    when(backendApiClient.get(eq(BASE + "/uex-factions?query={query}"), anyTypeRef(), eq("Bounty")))
        .thenReturn(List.of(new UexFactionOptionDto(UEX_FACTION, "Bounty Hunters Guild")));

    mockMvc
        .perform(get("/admin/factions/uex-factions").param("query", " Bounty "))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].name").value("Bounty Hunters Guild"));
    mockMvc
        .perform(get("/admin/factions/uex-factions").param("query", " "))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isEmpty());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aLinkChange_returnsTheFaction_andAChangedLinkIsAConflict() throws Exception {
    String link = BASE + "/{id}/uex-link";
    when(backendApiClient.put(
            link,
            new FactionUexLinkRequest("SET", UEX_FACTION, null, false),
            FactionLinkAdminDto.class,
            FACTION))
        .thenReturn(guild(UEX_FACTION, true));
    when(backendApiClient.put(
            link,
            new FactionUexLinkRequest("RELEASE", null, UEX_FACTION, true),
            FactionLinkAdminDto.class,
            FACTION))
        .thenThrow(new BackendServiceException("changed", null, 409));

    mockMvc
        .perform(
            post("/admin/factions/" + FACTION + "/uex-link")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"action\":\"SET\",\"uexFactionId\":\""
                        + UEX_FACTION
                        + "\",\"expectedUexFactionId\":null,\"expectedManual\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.manual").value(true))
        .andExpect(jsonPath("$.uexFactionName").value("Bounty Hunters Guild"));
    mockMvc
        .perform(
            post("/admin/factions/" + FACTION + "/uex-link")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"action\":\"RELEASE\",\"expectedUexFactionId\":\""
                        + UEX_FACTION
                        + "\",\"expectedManual\":true}"))
        .andExpect(status().isConflict());
  }
}
