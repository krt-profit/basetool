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

package de.greluc.krt.profit.basetool.frontend.reputation.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationEntryDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationFactionDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationResponse;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationScopeDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSetRequest;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationStandingDto;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MVC test of the admin's member tab „Ruf" (REQ-REP-003, REQ-REP-006): {@link
 * AdminMemberReputationPageController} renders the member's standings under the member's name and
 * tabs in the member's live-sync room, {@link AdminMemberReputationRelayController} relays a set
 * and a clear for the member in the path, and a member is refused both.
 */
@SpringBootTest
class AdminMemberReputationControllerMvcTest {

  private static final UUID MEMBER = UUID.fromString("5e5e5e5e-0000-4000-8000-000000000022");
  private static final String PAGE = "/admin/members/" + MEMBER + "/reputation";
  private static final String MEMBER_API = "/api/v1/reputation/admin/users/{userId}";
  private static final String MEMBER_SCOPE = MEMBER_API + "/factions/{factionId}/scopes/{scopeId}";

  private static final UUID RAYARI = UUID.fromString("fac70000-0000-4000-8000-000000000003");
  private static final UUID REPUTATION = UUID.fromString("5c0e0000-0000-4000-8000-000000000003");
  private static final MemberReputationStandingDto APPLICANT =
      new MemberReputationStandingDto(
          UUID.fromString("57a0d000-0000-4000-8000-000000000003"), "Applicant", null, false);

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /** An admin signed in through the identity provider, as the navigation needs one. */
  private static RequestPostProcessor admin() {
    return oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  @Test
  void theTabShowsTheMembersStandingsUnderTheMembersNameAndTabs() throws Exception {
    when(backendApiClient.get(MEMBER_API, MemberReputationResponse.class, MEMBER))
        .thenReturn(
            new MemberReputationResponse(
                List.of(
                    new MemberReputationFactionDto(
                        RAYARI,
                        "Rayari",
                        null,
                        List.of(
                            new MemberReputationScopeDto(
                                REPUTATION,
                                "Faction Reputation",
                                null,
                                List.of(APPLICANT),
                                null))))));
    when(backendApiClient.get("/api/v1/users/{id}", UserDto.class, MEMBER))
        .thenReturn(
            new UserDto(
                MEMBER,
                "pilot",
                "Pilot Alpha",
                "Pilot Alpha",
                null,
                1,
                null,
                Set.of(),
                Set.of(),
                null,
                false,
                false,
                true,
                null,
                null,
                0L,
                null,
                null));

    String html =
        mockMvc
            .perform(get(PAGE).with(admin()))
            .andExpect(status().isOk())
            .andExpect(view().name("reputation/admin/member-reputation"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("Ruf von Pilot Alpha")
        .contains("data-testid=\"member-tabs\"")
        .containsPattern("class=\"tab active\"[^>]*data-testid=\"member-tab-link-reputation\"")
        .contains("data-live-sync-topic=\"reputation:" + MEMBER + "\"")
        .contains("data-list-url=\"" + PAGE + "\"")
        .contains("data-testid=\"reputation-band\"")
        .contains("data-scope-id=\"" + REPUTATION + "\"")
        .contains(">Applicant<")
        .doesNotContain("??");
  }

  @Test
  void theListFragmentSkipsTheMember() throws Exception {
    when(backendApiClient.get(MEMBER_API, MemberReputationResponse.class, MEMBER))
        .thenReturn(new MemberReputationResponse(List.of()));

    mockMvc
        .perform(get(PAGE).param("fragment", "results").with(admin()))
        .andExpect(status().isOk())
        .andExpect(view().name("reputation/fragments/standings :: results"));

    verify(backendApiClient, never()).get(eq("/api/v1/users/{id}"), eq(UserDto.class), eq(MEMBER));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aSetAndAClearAreRelayedForTheMemberInThePath() throws Exception {
    when(backendApiClient.put(
            MEMBER_SCOPE,
            new MemberReputationSetRequest(APPLICANT.id(), null),
            MemberReputationEntryDto.class,
            MEMBER,
            RAYARI,
            REPUTATION))
        .thenReturn(
            new MemberReputationEntryDto(
                APPLICANT.id(), 0L, Instant.parse("2026-12-14T18:00:00Z")));

    mockMvc
        .perform(
            put(PAGE + "/factions/" + RAYARI + "/scopes/" + REPUTATION)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"standingId\":\"" + APPLICANT.id() + "\",\"version\":null}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(0));

    mockMvc
        .perform(
            delete(PAGE + "/factions/" + RAYARI + "/scopes/" + REPUTATION)
                .param("version", "0")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf()))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .delete(MEMBER_SCOPE + "?version={version}", Void.class, MEMBER, RAYARI, REPUTATION, 0L);
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberIsRefusedTheTabAndTheRelay() throws Exception {
    mockMvc.perform(get(PAGE)).andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(PAGE + "/factions/" + RAYARI + "/scopes/" + REPUTATION)
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"standingId\":\"" + APPLICANT.id() + "\",\"version\":null}"))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never())
        .get(eq(MEMBER_API), eq(MemberReputationResponse.class), eq(MEMBER));
    verify(backendApiClient, never())
        .put(eq(MEMBER_SCOPE), any(), eq(MemberReputationEntryDto.class), any(), any(), any());
  }
}
