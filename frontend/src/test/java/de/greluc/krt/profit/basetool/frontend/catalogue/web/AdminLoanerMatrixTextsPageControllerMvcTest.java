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
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMappedShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixTextDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixTextsDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerProposalSource;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerShipTypeOptionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextConfirmationRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextConfirmationResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextCountsDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextFlag;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextIgnoreRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextKind;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextMappingRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextStatus;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the open texts of the tab „Revisionen" and the tab „Texte", and relays the type picker's
 * search and the mapping writes, for administrators only (REQ-HANGAR-027…029).
 */
@SpringBootTest
class AdminLoanerMatrixTextsPageControllerMvcTest {

  private static final String BASE_URI = "/api/v1/catalog/admin/loaner-matrix";
  private static final UUID POLARIS = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID HULL_D = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID OPEN_TEXT = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  private static final UUID GROUPED_TEXT = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
  private static final UUID RESTING_TEXT = UUID.fromString("00000000-0000-0000-0000-0000000000a3");

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theRevisionsTabListsTheOpenTextsWithNothingPreselectedAndTheFlaggedOnesAlone()
      throws Exception {
    when(backendApiClient.get(eq(BASE_URI), eq(LoanerMatrixOverviewDto.class)))
        .thenReturn(
            new LoanerMatrixOverviewDto(
                null, null, null, null, 1, List.of(), 3, 0, List.of(openText(), groupedText())));

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    String card = html.substring(html.indexOf("data-testid=\"loaner-open-texts\""));
    card = card.substring(0, card.indexOf("</section>"));
    assertThat(card)
        .contains("data-testid=\"loaner-open-text-" + OPEN_TEXT + "\"")
        .contains("class=\"chip-picker\" data-loaner-picker")
        .contains("class=\"chip-picker__chips\" data-loaner-picker-chips")
        .containsPattern(
            "class=\"chip chip--data chip-picker__chip\"\\s+data-ship-type-id=\"" + POLARIS + "\"")
        .contains("class=\"chip-picker__remove\" data-trigger=\"loaner-picker-remove\"")
        .contains("Vorschlag aus dem Namensvergleich")
        .contains("Vorschlag aus der RSI-Identität")
        .contains("Gruppierte Form · einzeln bestätigen")
        .contains("0 von 1 ausgewählt · nichts ist vorausgewählt")
        .contains("Ausgewählte bestätigen")
        .doesNotContain("checked");
    assertThat(Pattern.compile("data-testid=\"loaner-open-text-select\"").matcher(card).results())
        .hasSize(1);
    assertThat(html).containsPattern("<span>Texte</span>\\s*<span class=\"tab-count\"[^>]*>3<");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theTextsTabListsEveryTextWithItsStateFilterCountsAndInlineEditor() throws Exception {
    when(backendApiClient.get(eq(BASE_URI + "/texts"), eq(LoanerMatrixTextsDto.class)))
        .thenReturn(
            new LoanerMatrixTextsDto(
                2, 0, new LoanerTextCountsDto(1, 0, 0, 1), List.of(openText(), restingText())));

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix/texts").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andExpect(view().name("catalogue/admin/loaner-matrix"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("id=\"loaner-texts\"")
        .doesNotContain("id=\"loaner-revisions\"")
        .containsPattern("<span>Revisionen</span>\\s*<span class=\"tab-count\"[^>]*>2<")
        .contains("id=\"loaner-text-search\"")
        .contains("name=\"loaner-text-filter\"")
        .containsPattern("<span>Ruht</span>\\s*<span class=\"krt-segmented__count\">1<")
        .contains("data-status=\"RESTING\"")
        .contains("Ruht: Polaris ist kein flugbereiter Spieltyp.")
        .contains("Wirkt sofort für alle Mitglieder.")
        .contains("data-loaner-editor hidden");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theTextsFragmentRendersOnlyTheTab() throws Exception {
    when(backendApiClient.get(eq(BASE_URI + "/texts"), eq(LoanerMatrixTextsDto.class)))
        .thenReturn(
            new LoanerMatrixTextsDto(
                0, 0, new LoanerTextCountsDto(1, 0, 0, 0), List.of(openText())));

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix/texts").param("fragment", "texts"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"loaner-texts-table\"")
        .doesNotContain("id=\"loaner-read-now\"");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePickerSearchAndTheWritesAreRelayed() throws Exception {
    when(backendApiClient.get(
            eq(BASE_URI + "/ship-types?kind={kind}&query={query}"),
            any(ParameterizedTypeReference.class),
            eq("LOANER"),
            eq("pol")))
        .thenReturn(List.of(new LoanerShipTypeOptionDto(POLARIS, "Polaris")));
    when(backendApiClient.put(
            eq(BASE_URI + "/texts/{id}/mapping"),
            any(LoanerTextMappingRequest.class),
            eq(LoanerMatrixTextDto.class),
            eq(OPEN_TEXT)))
        .thenReturn(openText());
    when(backendApiClient.post(
            eq(BASE_URI + "/texts/{id}/ignore"),
            any(LoanerTextIgnoreRequest.class),
            eq(LoanerMatrixTextDto.class),
            eq(OPEN_TEXT)))
        .thenReturn(openText());
    when(backendApiClient.post(
            eq(BASE_URI + "/texts/confirm"),
            any(LoanerTextConfirmationRequest.class),
            eq(LoanerTextConfirmationResultDto.class)))
        .thenReturn(new LoanerTextConfirmationResultDto(1));

    mockMvc
        .perform(
            get("/admin/loaner-matrix/ship-types")
                .param("kind", "LOANER")
                .param("q", "pol")
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].name").value("Polaris"));
    mockMvc
        .perform(
            post("/admin/loaner-matrix/texts/{id}/mapping", OPEN_TEXT)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"shipTypeIds\":[\"" + POLARIS + "\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.text").value("Polaris"));
    mockMvc
        .perform(
            post("/admin/loaner-matrix/texts/{id}/ignore", OPEN_TEXT)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/admin/loaner-matrix/texts/confirm")
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"texts\":[{\"id\":\""
                        + OPEN_TEXT
                        + "\",\"version\":0,\"shipTypeIds\":[\""
                        + POLARIS
                        + "\"]}]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.confirmed").value(1));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aMappingWithoutAShipTypeIsRefusedBeforeTheBackend() throws Exception {
    mockMvc
        .perform(
            post("/admin/loaner-matrix/texts/{id}/mapping", OPEN_TEXT)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"shipTypeIds\":[]}"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(backendApiClient);
  }

  @Test
  @WithMockUser(roles = "USER")
  void aMemberGetsNeitherTheTabNorTheSearchNorAWrite() throws Exception {
    mockMvc.perform(get("/admin/loaner-matrix/texts")).andExpect(status().isForbidden());
    mockMvc
        .perform(
            get("/admin/loaner-matrix/ship-types")
                .param("kind", "SHIP")
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/admin/loaner-matrix/texts/{id}/ignore", OPEN_TEXT)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never()).get(eq(BASE_URI + "/texts"), eq(LoanerMatrixTextsDto.class));
    verify(backendApiClient, never())
        .get(
            startsWith(BASE_URI + "/ship-types"),
            any(ParameterizedTypeReference.class),
            any(Object[].class));
    verify(backendApiClient, never())
        .post(startsWith(BASE_URI + "/texts"), any(), any(Class.class), any(Object[].class));
    verify(backendApiClient, never())
        .post(startsWith(BASE_URI + "/texts"), any(), any(Class.class));
  }

  private static LoanerMatrixTextDto openText() {
    LoanerMappedShipTypeDto polaris = new LoanerMappedShipTypeDto(POLARIS, "Polaris", false);
    return new LoanerMatrixTextDto(
        OPEN_TEXT,
        0,
        LoanerTextKind.LOANER,
        "Polaris",
        LoanerTextStatus.OPEN,
        List.of(),
        polaris,
        LoanerProposalSource.NAME_MATCH,
        null);
  }

  private static LoanerMatrixTextDto groupedText() {
    LoanerMappedShipTypeDto hullD = new LoanerMappedShipTypeDto(HULL_D, "Hull D", false);
    return new LoanerMatrixTextDto(
        GROUPED_TEXT,
        0,
        LoanerTextKind.SHIP,
        "Hull D, E",
        LoanerTextStatus.OPEN,
        List.of(),
        hullD,
        LoanerProposalSource.RSI_IDENTITY,
        LoanerTextFlag.GROUPED);
  }

  private static LoanerMatrixTextDto restingText() {
    return new LoanerMatrixTextDto(
        RESTING_TEXT,
        3,
        LoanerTextKind.LOANER,
        "Polaris (old)",
        LoanerTextStatus.RESTING,
        List.of(new LoanerMappedShipTypeDto(POLARIS, "Polaris", true)),
        null,
        null,
        null);
  }
}
