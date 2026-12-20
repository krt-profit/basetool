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

import static org.assertj.core.api.Assertions.assertThat;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionChangeRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionCreateRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.P4kCorrectionDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The P4K corrections page over MVC (REQ-P4K-108): the page with its list, form, lift confirmation
 * and scmdb panel, and its JSON proxy relaying the list with its filters, a read, a create, a
 * change and a lift for a curator and an admin, the backend's refusals relayed with their status
 * and detail, and a member refused.
 */
@SpringBootTest
class AdminP4kCorrectionsPageControllerMvcTest {

  private static final String BASE = "/api/v1/catalog/admin/import/p4k/corrections";
  private static final String LIST =
      BASE
          + "?lifted={lifted}&source={source}&kind={kind}&recordGuid={recordGuid}"
          + "&fieldPath={fieldPath}&page={page}&size={size}";
  private static final String PAGE = "/admin/p4k-corrections";
  private static final UUID CORRECTION = UUID.fromString("00000000-0000-4000-8000-0000000000c1");
  private static final UUID RECORD = UUID.fromString("00000000-0000-4000-8000-0000000000c2");
  private static final String CURATOR = "CATALOGUE_CORRECT";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  private static P4kCorrectionDto correction(long version, String value) {
    return new P4kCorrectionDto(
        CORRECTION.toString(),
        version,
        "ITEM",
        RECORD.toString(),
        "code",
        null,
        "CURATOR",
        value,
        "\"GORGON\"",
        "\"GORGON\"",
        "Hersteller-Code ist falsch",
        "Manufacturer code is wrong",
        null,
        null,
        "2026-12-19T10:00:00Z",
        null,
        null,
        null,
        null,
        List.of());
  }

  private static String createBody(String reasonDe) {
    return """
    {"kind":"ITEM","recordGuid":"%s","fieldPath":"code","correctedValue":"\\"GORG\\"",
     "reasonDe":"%s","reasonEn":"Manufacturer code is wrong"}
    """
        .formatted(RECORD, reasonDe);
  }

  private static String changeBody() {
    return """
    {"correctedValue":"\\"GRGN\\"","reasonDe":"Hersteller-Code ist falsch",
     "reasonEn":"Manufacturer code is wrong","version":3}
    """;
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aCurator_getsTheListTheFormTheLiftAndTheScmdbPanel() throws Exception {
    String html =
        mockMvc
            .perform(get(PAGE).locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(
            "id=\"krt-p4k-corrections\"",
            "id=\"krt-p4k-corrections-filter\"",
            "id=\"krt-p4k-corrections-pager\"",
            "id=\"krt-p4k-correction-form\"",
            "id=\"krt-p4k-correction-lift\"",
            "id=\"krt-p4k-scmdb\"",
            "id=\"krt-p4k-scmdb-read\"",
            "id=\"krt-p4k-scmdb-disable-reason\"",
            "maxlength=\"300\"",
            "maxlength=\"255\"",
            "Aktive scmdb-Korrekturen",
            "'formCreateTitle': \"Neue Korrektur\"",
            "'statePending': \"Ab dem n",
            "'source.SCMDB': \"scmdb\"",
            "'kind.ITEM':",
            "'scmdbDisable': \"Deaktivieren\"",
            "'scmdbOutcome.READ': \"Neue Liste gelesen\"",
            "/js/catalogue/p4k-corrections.js");
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void theList_relaysTheFiltersAndThePage() throws Exception {
    when(backendApiClient.get(
            eq(LIST),
            any(ParameterizedTypeReference.class),
            eq(false),
            eq("CURATOR"),
            eq("ITEM"),
            eq(RECORD.toString()),
            eq("code"),
            eq(1),
            eq(25)))
        .thenReturn(
            new PageResponse<>(List.of(correction(3, "\"GORG\"")), 1, 25, 26, 2, List.of()));

    mockMvc
        .perform(
            get(PAGE + "/corrections")
                .param("source", "CURATOR")
                .param("kind", "ITEM")
                .param("recordGuid", RECORD.toString())
                .param("fieldPath", "code")
                .param("page", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].id").value(CORRECTION.toString()))
        .andExpect(jsonPath("$.content[0].correctedValue").value("\"GORG\""))
        .andExpect(jsonPath("$.totalPages").value(2));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void oneCorrection_isRelayed_andAMissingOneIsNotFound() throws Exception {
    UUID missing = UUID.fromString("00000000-0000-4000-8000-0000000000c9");
    when(backendApiClient.get(BASE + "/{id}", P4kCorrectionDto.class, CORRECTION))
        .thenReturn(correction(3, "\"GORG\""));
    when(backendApiClient.get(BASE + "/{id}", P4kCorrectionDto.class, missing))
        .thenThrow(new BackendServiceException("missing", null, 404));

    mockMvc
        .perform(get(PAGE + "/corrections/{id}", CORRECTION))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(3))
        .andExpect(jsonPath("$.rawValue").value("\"GORGON\""));
    mockMvc.perform(get(PAGE + "/corrections/{id}", missing)).andExpect(status().isNotFound());
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aCreate_isRelayedAsCreated() throws Exception {
    when(backendApiClient.post(
            BASE,
            new P4kCorrectionCreateRequest(
                "ITEM",
                RECORD,
                "code",
                null,
                "\"GORG\"",
                "Hersteller-Code ist falsch",
                "Manufacturer code is wrong",
                null),
            P4kCorrectionDto.class))
        .thenReturn(correction(0, "\"GORG\""));

    mockMvc
        .perform(
            post(PAGE + "/corrections")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody("Hersteller-Code ist falsch")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(CORRECTION.toString()))
        .andExpect(jsonPath("$.version").value(0));
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aCreateWithoutAReason_isRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post(PAGE + "/corrections")
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody("  ")))
        .andExpect(status().isBadRequest());

    verify(backendApiClient, never()).post(eq(BASE), any(), eq(P4kCorrectionDto.class));
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aCreateTheBackendRefuses_isRelayedWithItsDetail() throws Exception {
    when(backendApiClient.post(eq(BASE), any(), eq(P4kCorrectionDto.class)))
        .thenThrow(
            new BackendServiceException(
                "taken",
                null,
                409,
                "CONFLICT",
                null,
                List.of(),
                "A live correction already holds this address."));

    mockMvc
        .perform(
            post(PAGE + "/corrections")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody("Hersteller-Code ist falsch")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("A live correction already holds this address."));
  }

  @Test
  @WithMockUser(authorities = {"ROLE_KRT_MEMBER", CURATOR})
  void aChange_relaysTheVersion_andAStaleOneIsAConflict() throws Exception {
    P4kCorrectionChangeRequest change =
        new P4kCorrectionChangeRequest(
            "\"GRGN\"", "Hersteller-Code ist falsch", "Manufacturer code is wrong", null, 3L);
    when(backendApiClient.put(BASE + "/{id}", change, P4kCorrectionDto.class, CORRECTION))
        .thenReturn(correction(4, "\"GRGN\""))
        .thenThrow(new BackendServiceException("stale", null, 409));

    mockMvc
        .perform(
            put(PAGE + "/corrections/{id}", CORRECTION)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(changeBody()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(4))
        .andExpect(jsonPath("$.correctedValue").value("\"GRGN\""));
    mockMvc
        .perform(
            put(PAGE + "/corrections/{id}", CORRECTION)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(changeBody()))
        .andExpect(status().isConflict());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aLift_relaysTheVersion() throws Exception {
    when(backendApiClient.delete(
            BASE + "/{id}?version={version}", P4kCorrectionDto.class, CORRECTION, 3L))
        .thenReturn(correction(4, "\"GORG\""));

    mockMvc
        .perform(delete(PAGE + "/corrections/{id}", CORRECTION).param("version", "3").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(4));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMember_isRefusedEveryRoute() throws Exception {
    mockMvc.perform(get(PAGE)).andExpect(status().isForbidden());
    mockMvc.perform(get(PAGE + "/corrections")).andExpect(status().isForbidden());
    mockMvc.perform(get(PAGE + "/corrections/{id}", CORRECTION)).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(PAGE + "/corrections")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody("Hersteller-Code ist falsch")))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            put(PAGE + "/corrections/{id}", CORRECTION)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(changeBody()))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(delete(PAGE + "/corrections/{id}", CORRECTION).param("version", "3").with(csrf()))
        .andExpect(status().isForbidden());
  }
}
