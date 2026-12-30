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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintBackendClient;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintOverviewEntryDto;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.BlueprintOverviewOwnerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.web.CatalogueCorrectionMarkers;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.web.GlobalBindingAdvice;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

/** Unit tests for {@link BlueprintOverviewPageController}: model population and owner relay. */
@ExtendWith(MockitoExtension.class)
class BlueprintOverviewPageControllerTest {

  /** The URI template of one page of the availability list. */
  private static final String OVERVIEW_URI =
      "/api/v1/personal-blueprints/overview?page={page}&size={size}";

  @Mock private BackendApiClient backendApiClient;
  @Mock private CatalogueCorrectionMarkers markers;
  private BlueprintOverviewPageController controller;

  @BeforeEach
  void setUp() {
    controller =
        new BlueprintOverviewPageController(new BlueprintBackendClient(backendApiClient), markers);
  }

  @Test
  void view_populatesOverviewAndPageEnvelope_withDefaults() {
    PageResponse<BlueprintOverviewEntryDto> page =
        new PageResponse<>(
            List.of(new BlueprintOverviewEntryDto("aurora", "Aurora MR", 3L)),
            0,
            50,
            1,
            1,
            List.of());
    when(backendApiClient.get(eq(OVERVIEW_URI), anyTypeRef(), eq(0), eq(50))).thenReturn(page);

    Model model = new ExtendedModelMap();
    String view = controller.view(null, null, null, null, null, model);

    assertEquals("blueprint/blueprint-overview", view);
    Object overview = model.getAttribute("overview");
    assertTrue(overview instanceof List<?> && ((List<?>) overview).size() == 1);
    assertEquals(page, model.getAttribute("overviewPage"));
    verify(markers).products(List.of("aurora"));
    assertEquals(List.of(10, 50, 100), model.getAttribute("pageSizes"));
  }

  @Test
  void view_nonWhitelistedSize_fallsBackToDefault() {
    when(backendApiClient.get(eq(OVERVIEW_URI), anyTypeRef(), eq(2), eq(50)))
        .thenReturn(new PageResponse<BlueprintOverviewEntryDto>(List.of(), 2, 50, 0, 0, List.of()));

    controller.view(2, 1000, null, null, null, new ExtendedModelMap());

    verify(backendApiClient).get(eq(OVERVIEW_URI), anyTypeRef(), eq(2), eq(50));
  }

  @Test
  void view_search_isRelayedAsUriVariable_andEchoedTrimmed() {
    when(backendApiClient.get(
            eq(OVERVIEW_URI + "&search={search}"), anyTypeRef(), eq(0), eq(10), eq("Aurora")))
        .thenReturn(new PageResponse<BlueprintOverviewEntryDto>(List.of(), 0, 10, 0, 0, List.of()));

    Model model = new ExtendedModelMap();
    controller.view(0, 10, "  Aurora  ", null, null, model);

    verify(backendApiClient)
        .get(eq(OVERVIEW_URI + "&search={search}"), anyTypeRef(), eq(0), eq(10), eq("Aurora"));
    assertEquals("Aurora", model.getAttribute("search"));
  }

  @Test
  void view_fragmentResults_returnsResultsFragmentView() {
    when(backendApiClient.get(eq(OVERVIEW_URI), anyTypeRef(), eq(0), eq(50)))
        .thenReturn(new PageResponse<BlueprintOverviewEntryDto>(List.of(), 0, 50, 0, 0, List.of()));

    Model model = new ExtendedModelMap();
    String view = controller.view(null, null, null, null, "results", model);

    assertEquals("blueprint/blueprint-overview :: results", view);
    assertEquals(List.of(10, 50, 100), model.getAttribute("pageSizes"));
  }

  @Test
  void view_onBackendError_setsErrorKey_andEmptyOverview() {
    when(backendApiClient.get(any(String.class), anyTypeRef(), any(Object[].class)))
        .thenThrow(new RuntimeException("boom"));

    Model model = new ExtendedModelMap();
    String view = controller.view(null, null, null, null, null, model);

    assertEquals("blueprint/blueprint-overview", view);
    assertEquals("error.blueprintOverview.load", model.getAttribute("error"));
    assertTrue(((List<?>) model.getAttribute("overview")).isEmpty());
  }

  @Test
  void owners_preservesMagazineFamilyKey() throws Exception {
    try (var backend = BackendClientHarness.start()) {
      backend.answerJson(
          """
          [{"ownerName":"Alpha","orgUnitMember":true}]
          """);
      var client = new BlueprintBackendClient(backend.backendApiClient());
      MockMvcBuilders.standaloneSetup(new BlueprintOverviewPageController(client, markers))
          .setControllerAdvice(new GlobalBindingAdvice())
          .build()
          .perform(
              get(
                  URI.create(
                      "/blueprint-overview/owners?productKey=%20mag%3Acafe%CC%81%20magazine")))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$[0].ownerName").value("Alpha"));

      backend.expect(
          "GET",
          "/api/v1/personal-blueprints/overview/owners?productKey=%20mag%3Acaf%C3%A9%20magazine");
    }
  }

  @Test
  void owners_relaysProductKey_asUriVariable_andReturnsList() {
    when(backendApiClient.get(
            contains("/api/v1/personal-blueprints/overview/owners?productKey={productKey}"),
            anyTypeRef(),
            eq("aurora")))
        .thenReturn(List.of(new BlueprintOverviewOwnerDto("Alpha", true)));

    List<BlueprintOverviewOwnerDto> result = controller.owners("aurora");

    assertEquals(1, result.size());
    assertEquals("Alpha", result.get(0).ownerName());
  }

  @Test
  void owners_onBackendError_returnsEmptyList() {
    when(backendApiClient.get(any(String.class), anyTypeRef(), eq("aurora")))
        .thenThrow(new RuntimeException("boom"));

    assertTrue(controller.owners("aurora").isEmpty());
  }
}
