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

package de.greluc.krt.profit.basetool.frontend.blueprint.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasDecision;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasDecisionRequest;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintAliasReviewRow;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.web.HandleDisplay;
import java.util.List;
import java.util.UUID;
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

/** Exercises the protected alias queue, rendered evidence and decision relay. */
@SpringBootTest
class AdminBlueprintAliasReviewControllerMvcTest {

  private static final String PAGE = "/admin/blueprint-alias-reviews";
  private static final String API = "/api/v1/blueprint-alias-reviews";
  private static final UUID ID = UUID.fromString("7096a92d-6742-4659-9189-331e74f01ad5");

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void reviewerSeesEvidenceAndTheVersionedDecisionDialog() throws Exception {
    var proposal =
        new BlueprintAliasReviewRow(
            ID, 4L, "<alias>", "product-1", "Catalogue item", null, "Test Member", 3);
    var erasedProposal =
        new BlueprintAliasReviewRow(
            UUID.randomUUID(),
            1L,
            "alternate",
            "product-1",
            "Catalogue item",
            null,
            HandleDisplay.SENTINEL,
            1);
    when(backendApiClient.get(eq(API + "?page={page}&size={size}"), anyTypeRef(), eq(0), eq(25)))
        .thenReturn(new PageResponse<>(List.of(proposal, erasedProposal), 0, 25, 2, 1, List.of()));
    String html =
        mvc.perform(get(PAGE).param("lang", "en"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html)
        .contains(
            "&lt;alias&gt;",
            "Catalogue item",
            "Test Member",
            ">Anonymised</td>",
            ">3</td>",
            "data-version=\"4\"",
            "value=\"APPROVE\"",
            "value=\"REJECT\"",
            "value=\"RETARGET\"",
            "data-search-url=\"/admin/default-blueprints/search\"")
        .doesNotContain(HandleDisplay.SENTINEL);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void decisionsReachTheBackendWithTheDisplayedVersion() throws Exception {
    mvc.perform(
            post(PAGE + "/{id}/decision", ID)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":4,\"decision\":\"REJECT\"}"))
        .andExpect(status().isNoContent());
    verify(backendApiClient)
        .post(
            API + "/{id}/decision",
            new BlueprintAliasDecisionRequest(4L, BlueprintAliasDecision.REJECT, null),
            Void.class,
            ID);
  }

  @Test
  @WithMockUser(roles = "MEMBER")
  void memberCannotReadTheQueueOrSubmitADecision() throws Exception {
    mvc.perform(get(PAGE)).andExpect(status().isForbidden());
    mvc.perform(
            post(PAGE + "/{id}/decision", ID)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":4,\"decision\":\"APPROVE\"}"))
        .andExpect(status().isForbidden());
  }
}
