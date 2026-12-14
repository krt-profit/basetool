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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSharingDto;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSharingRequest;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Verifies the profile's reputation sharing section (REQ-REP-008): the toggle with the stored value
 * and version, off at version 0 when the setting cannot be read, the in-place save with its relayed
 * conflict, and the no-script form post with an unticked box.
 */
@SpringBootTest
class ProfileReputationSharingMvcTest {

  private static final String BACKEND = "/api/v1/reputation/me/sharing";
  private static final String FORM = "id=\"profile-reputation-sharing-form\"";

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void theSectionShowsTheStoredChoiceAndItsVersion() throws Exception {
    when(backendApiClient.get(BACKEND, MemberReputationSharingDto.class))
        .thenReturn(new MemberReputationSharingDto(true, 3L));

    assertThat(profile())
        .contains(FORM, "href=\"#profile-section-reputation-sharing\"")
        .contains("8 · Ruf freigeben", "Meinen Ruf dem ganzen Kartell zeigen")
        .containsPattern("id=\"shareGlobally\"[^>]*checked")
        .containsPattern(FORM + "(?s).*?name=\"version\"[^>]*value=\"3\"");
  }

  @Test
  void aFailedReadShowsTheToggleOffAtVersionZero() throws Exception {
    when(backendApiClient.get(BACKEND, MemberReputationSharingDto.class))
        .thenThrow(new BackendServiceException("down", null, 503));

    assertThat(profile())
        .doesNotContainPattern("id=\"shareGlobally\"[^>]*checked")
        .containsPattern(FORM + "(?s).*?name=\"version\"[^>]*value=\"0\"");
  }

  @Test
  void anAjaxSaveRelaysTheChoiceAndAnswersWithTheNewVersion() throws Exception {
    when(backendApiClient.put(eq(BACKEND), any(), eq(MemberReputationSharingDto.class)))
        .thenReturn(new MemberReputationSharingDto(true, 1L));

    mockMvc
        .perform(
            post("/profile/reputation-sharing")
                .with(oidcLogin())
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shareGlobally\":true,\"version\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shareGlobally").value(true))
        .andExpect(jsonPath("$.version").value(1));

    verify(backendApiClient)
        .put(
            BACKEND,
            new MemberReputationSharingRequest(true, 0L),
            MemberReputationSharingDto.class);
  }

  @Test
  void aStaleAjaxSaveRelaysTheConflict() throws Exception {
    when(backendApiClient.put(eq(BACKEND), any(), eq(MemberReputationSharingDto.class)))
        .thenThrow(
            new BackendServiceException(
                "stale", null, 409, "OPTIMISTIC_LOCK", null, List.of(), "Changed meanwhile."));

    mockMvc
        .perform(
            post("/profile/reputation-sharing")
                .with(oidcLogin())
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shareGlobally\":false,\"version\":1}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK"));
  }

  @Test
  void theNoScriptFormPostWithAnUntickedBoxSavesOffAndRedirects() throws Exception {
    mockMvc
        .perform(
            post("/profile/reputation-sharing")
                .with(oidcLogin())
                .with(csrf())
                .param("_shareGlobally", "on")
                .param("version", "2"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/profile"))
        .andExpect(flash().attribute("successToast", "notification.success.save"));

    verify(backendApiClient)
        .put(
            BACKEND,
            new MemberReputationSharingRequest(false, 2L),
            MemberReputationSharingDto.class);
  }

  @Test
  void aStaleNoScriptFormPostShowsTheConflictToast() throws Exception {
    when(backendApiClient.put(eq(BACKEND), any(), eq(MemberReputationSharingDto.class)))
        .thenThrow(new BackendServiceException("stale", null, 409));

    mockMvc
        .perform(
            post("/profile/reputation-sharing")
                .with(oidcLogin())
                .with(csrf())
                .param("shareGlobally", "true")
                .param("version", "1"))
        .andExpect(status().is3xxRedirection())
        .andExpect(flash().attribute("errorToast", "error.concurrency.conflict"));
  }

  /**
   * Renders the profile page in German.
   *
   * @return the HTML
   * @throws Exception if the request fails
   */
  private String profile() throws Exception {
    return mockMvc
        .perform(get("/profile").locale(Locale.GERMAN).with(oidcLogin()))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
