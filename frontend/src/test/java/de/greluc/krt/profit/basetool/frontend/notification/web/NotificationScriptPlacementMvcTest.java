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

package de.greluc.krt.profit.basetool.frontend.notification.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.patchchange.model.HomeLocationPromptDto;
import de.greluc.krt.profit.basetool.frontend.patchchange.web.HomeLocationGate;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The bell's script loads exactly where the bell renders (REQ-NOTIF-006): on a signed-in member's
 * full page, and neither on a bare page such as the home-location gate's nor on a page an anonymous
 * visitor sees, where it would report the bell's missing strings and poll a count the gate refuses.
 */
@SpringBootTest
class NotificationScriptPlacementMvcTest {

  /** The backend read behind the home-location page. */
  private static final String PROMPT = "/api/v1/patch-changes/me/home-location";

  /** A full-layout page that renders for an anonymous visitor and a member alike. */
  private static final String FULL_PAGE = "/impressum";

  /** The bell's module script, under its plain or its content-hashed URL. */
  private static final Pattern NOTIFICATION_SCRIPT =
      Pattern.compile(
          "<script\\b[^>]*\\bsrc=\"/js/notification/notifications(?:-[0-9a-f]+)?\\.js\"");

  /** The bell's container. */
  private static final String BELL = "id=\"notification-bell\"";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @WithMockUser
  void theHomeLocationGatePageLoadsNoNotificationScript() throws Exception {
    when(backendApiClient.get(PROMPT, HomeLocationPromptDto.class))
        .thenThrow(new BackendServiceException("backend down", null, 503));

    String page =
        mockMvc
            .perform(get(HomeLocationGate.PAGE_PATH))
            .andExpect(status().isOk())
            .andExpect(view().name("patchchange/home-location"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(page).doesNotContain(BELL).doesNotContainPattern(NOTIFICATION_SCRIPT);
  }

  @Test
  void anAnonymousVisitorsFullPageLoadsNoNotificationScript() throws Exception {
    assertThat(render())
        .contains("<header>")
        .doesNotContain(BELL)
        .doesNotContainPattern(NOTIFICATION_SCRIPT);
  }

  @Test
  @WithMockUser
  void aSignedInMembersFullPageLoadsTheNotificationScriptBesideTheBell() throws Exception {
    assertThat(render()).contains(BELL).containsPattern(NOTIFICATION_SCRIPT);
  }

  /**
   * Renders the full-layout page for the current caller.
   *
   * @return the rendered page
   * @throws Exception if the request fails
   */
  private @NotNull String render() throws Exception {
    return mockMvc
        .perform(get(FULL_PAGE))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
