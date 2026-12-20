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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbDisableDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbDisableRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ScmdbStateDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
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

/**
 * The scmdb panel's JSON proxy over MVC (REQ-P4K-097, REQ-P4K-099): the state, a read, a disable
 * and an enable relayed for a curator and an admin, the backend's refusals relayed with their
 * status and detail, and a member refused.
 */
@SpringBootTest
class AdminP4kScmdbRelayControllerMvcTest {

  private static final String BASE = "/api/v1/catalog/admin/import/p4k/scmdb";
  private static final String PAGE = "/admin/p4k-corrections/scmdb";
  private static final UUID CORRECTION = UUID.fromString("00000000-0000-4000-8000-0000000000b1");
  private static final UUID DISABLE = UUID.fromString("00000000-0000-4000-8000-0000000000b2");
  private static final UUID RECORD = UUID.fromString("00000000-0000-4000-8000-0000000000b3");
  private static final String CURATOR = "CATALOGUE_CORRECT";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  private static ScmdbDisableDto disable() {
    return new ScmdbDisableDto(
        DISABLE.toString(),
        1,
        "BLUEPRINT",
        RECORD.toString(),
        "quantity",
        "4",
        "The game data is right",
        "2026-12-02T10:00:00Z");
  }

  private static ScmdbStateDto state(String outcome, String mismatchSince) {
    P4kCorrectionDto correction =
        new P4kCorrectionDto(
            CORRECTION.toString(),
            2,
            "BLUEPRINT",
            RECORD.toString(),
            "craftTimeSeconds",
            null,
            "SCMDB",
            "120",
            "90",
            "90",
            null,
            "Craft time is 120 s in game",
            null,
            null,
            "2026-12-01T10:00:00Z",
            null,
            null,
            null,
            null,
            List.of());
    return new ScmdbStateDto(
        "4.4.0-live.12913000",
        "2026-12-01T09:00:00Z",
        12,
        3,
        5,
        2,
        12913470L,
        "2026-12-03T09:00:00Z",
        outcome,
        "2026-12-01T09:00:00Z",
        mismatchSince,
        List.of(correction),
        List.of(disable()));
  }

  private static String disableBody(String reason) {
    return """
    {"correctionId":"%s","version":2,"reason":"%s"}
    """
        .formatted(CORRECTION, reason);
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aCurator_readsTheStateWithTheMismatchTheCorrectionsAndTheDisables() throws Exception {
    when(backendApiClient.get(BASE, ScmdbStateDto.class))
        .thenReturn(state("NO_FILE_FOR_BUILD", "2026-12-02T09:00:00Z"));

    mockMvc
        .perform(get(PAGE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.setVersion").value("4.4.0-live.12913000"))
        .andExpect(jsonPath("$.blueprintPools").value(3))
        .andExpect(jsonPath("$.lastOutcome").value("NO_FILE_FOR_BUILD"))
        .andExpect(jsonPath("$.buildChangeNumber").value(12913470))
        .andExpect(jsonPath("$.mismatchSince").value("2026-12-02T09:00:00Z"))
        .andExpect(jsonPath("$.corrections[0].id").value(CORRECTION.toString()))
        .andExpect(jsonPath("$.corrections[0].version").value(2))
        .andExpect(jsonPath("$.corrections[0].reasonEn").value("Craft time is 120 s in game"))
        .andExpect(jsonPath("$.disables[0].expectedValue").value("4"))
        .andExpect(jsonPath("$.disables[0].reason").value("The game data is right"));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdminsRead_returnsTheStateTheReadLeft() throws Exception {
    when(backendApiClient.post(BASE + "/read", null, ScmdbStateDto.class))
        .thenReturn(state("READ", null));

    mockMvc
        .perform(post(PAGE + "/read").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastOutcome").value("READ"))
        .andExpect(jsonPath("$.mismatchSince").doesNotExist());
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aReadTheBackendRefuses_isRelayedWithItsStatusAndDetail() throws Exception {
    when(backendApiClient.post(BASE + "/read", null, ScmdbStateDto.class))
        .thenThrow(
            new BackendServiceException(
                "busy", null, 409, "CONFLICT", null, List.of(), "A P4K import is running."));

    mockMvc
        .perform(post(PAGE + "/read").with(csrf()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("A P4K import is running."));
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aDisable_isRelayedAsCreated() throws Exception {
    when(backendApiClient.post(
            BASE + "/disables",
            new ScmdbDisableRequest(CORRECTION, 2L, "The game data is right"),
            ScmdbDisableDto.class))
        .thenReturn(disable());

    mockMvc
        .perform(
            post(PAGE + "/disables")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody("The game data is right")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(DISABLE.toString()))
        .andExpect(jsonPath("$.reason").value("The game data is right"));
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aDisableTheBackendRefuses_isRelayedWithItsDetail() throws Exception {
    when(backendApiClient.post(
            BASE + "/disables",
            new ScmdbDisableRequest(CORRECTION, 2L, "Not scmdb"),
            ScmdbDisableDto.class))
        .thenThrow(
            new BackendServiceException(
                "refused",
                null,
                400,
                "BAD_REQUEST",
                null,
                List.of(),
                "Only a live scmdb correction can be disabled."));

    mockMvc
        .perform(
            post(PAGE + "/disables")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody("Not scmdb")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Only a live scmdb correction can be disabled."));
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aBlankReason_isRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post(PAGE + "/disables")
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody("   ")))
        .andExpect(status().isBadRequest());

    verify(backendApiClient, never())
        .post(eq(BASE + "/disables"), any(), eq(ScmdbDisableDto.class));
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void anEnable_relaysTheVersion_andAStaleOneIsAConflict() throws Exception {
    when(backendApiClient.delete(
            BASE + "/disables/{id}?version={version}", Void.class, DISABLE, 0L))
        .thenThrow(new BackendServiceException("stale", null, 409));

    mockMvc
        .perform(delete(PAGE + "/disables/{id}", DISABLE).param("version", "1").with(csrf()))
        .andExpect(status().isNoContent());
    verify(backendApiClient)
        .delete(BASE + "/disables/{id}?version={version}", Void.class, DISABLE, 1L);

    mockMvc
        .perform(delete(PAGE + "/disables/{id}", DISABLE).param("version", "0").with(csrf()))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMember_isRefusedEveryRoute() throws Exception {
    mockMvc.perform(get(PAGE)).andExpect(status().isForbidden());
    mockMvc.perform(post(PAGE + "/read").with(csrf())).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(PAGE + "/disables")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(disableBody("The game data is right")))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(delete(PAGE + "/disables/{id}", DISABLE).param("version", "1").with(csrf()))
        .andExpect(status().isForbidden());
  }
}
