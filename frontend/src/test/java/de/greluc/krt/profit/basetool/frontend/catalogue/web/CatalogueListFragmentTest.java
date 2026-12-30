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

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueListBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.LoanerMatrixBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.ShipTypeLoanerBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipDataLoaners;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import de.greluc.krt.profit.basetool.frontend.kernel.security.FrontendAuthHelperService;
import de.greluc.krt.profit.basetool.frontend.support.ReauthPageMvc;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;

/** Checks that a failed catalogue refresh cannot replace a displayed list (REQ-ADMIN-004). */
class CatalogueListFragmentTest {

  private static final String MATERIALS = "/admin/materials?fragment=results";
  private static final String LOCATIONS = "/admin/locations?fragment=results";
  private static final String SHIPS = "/ship-data?fragment=results";
  private static final String MANUFACTURERS = "/ship-data?fragment=manufacturers";
  private static final String MATERIAL_PAGE =
      """
      {"content":[{"name":"Ore","type":"RAW"}],"page":0,"size":25,"totalElements":1,"totalPages":1}
      """;
  private static final String NO_MATCHES =
      """
      {"content":[],"page":0,"size":25,"totalElements":0,"totalPages":0}
      """;

  private BackendClientHarness backend;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    BackendApiClient client = backend.backendApiClient();
    CatalogueBackendClient catalogue = new CatalogueBackendClient(client);
    CatalogueListBackendClient lists = new CatalogueListBackendClient(client);
    CatalogueCacheEviction eviction = new CatalogueCacheEviction(client);
    mvc =
        ReauthPageMvc.standalone(
            new AdminMaterialsPageController(catalogue, eviction, lists),
            new AdminLocationsPageController(catalogue, eviction, lists),
            new ShipDataPageController(
                catalogue,
                lists,
                new LoanerMatrixBackendClient(client),
                new ShipTypeLoanerBackendClient(client),
                mock(FrontendAuthHelperService.class),
                mock(CatalogueCorrectionMarkers.class)));
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @ParameterizedTest
  @ValueSource(strings = {MATERIALS, LOCATIONS, SHIPS, MANUFACTURERS})
  void aFailedFragmentKeepsTheBackendStatus(String url) throws Exception {
    backend.answerProblem(503, "SERVICE_UNAVAILABLE");

    mvc.perform(get(url).param("query", "ore").header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isServiceUnavailable());
  }

  @ParameterizedTest
  @ValueSource(strings = {MATERIALS, LOCATIONS, SHIPS, MANUFACTURERS})
  void aMissingPageCannotReplaceTheDisplayedList(String url) throws Exception {
    backend.answerEmpty();
    backend.answerProblem(503, "SERVICE_UNAVAILABLE");

    mvc.perform(get(url).header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isBadGateway());
  }

  @ParameterizedTest
  @ValueSource(strings = {"/admin/materials", "/admin/locations", "/ship-data"})
  void theFullPageStillDisplaysItsErrorBanner(String path) throws Exception {
    backend.answerProblem(503, "SERVICE_UNAVAILABLE");

    mvc.perform(get(path)).andExpect(status().isOk()).andExpect(model().attributeExists("error"));
  }

  @Test
  void aSearchWithNoMatchesDoesNotDependOnLocationSuggestions() throws Exception {
    backend.answerJson(NO_MATCHES);
    backend.answerProblem(503, "SERVICE_UNAVAILABLE");

    mvc.perform(get(LOCATIONS).param("query", "ore"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("locations", List.of()))
        .andExpect(model().attributeDoesNotExist("error"));
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aMissingRefinedMaterialPageRejectsTheFragment(boolean secondPage) throws Exception {
    backend.answerJson(MATERIAL_PAGE);
    if (secondPage) {
      backend.answerJson(
          """
          {"content":[{"name":"Ore"}],"page":0,"size":1,"totalElements":2,"totalPages":2}
          """);
    }
    backend.answerEmpty();
    backend.answerJson("[]");

    mvc.perform(get(MATERIALS).header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isBadGateway());
  }

  @Test
  void missingCategoriesRejectTheMaterialFragment() throws Exception {
    backend.answerJson(MATERIAL_PAGE);
    backend.answerJson(MATERIAL_PAGE);
    backend.answerEmpty();

    mvc.perform(get(MATERIALS).header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isBadGateway());
  }

  @Test
  void anEmptyCategoryListIsAValidResponse() throws Exception {
    backend.answerJson(MATERIAL_PAGE);
    backend.answerJson(MATERIAL_PAGE);
    backend.answerJson("[]");

    mvc.perform(get(MATERIALS).header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("categories", List.of()));
  }

  @Test
  void aMaterialSearchWithNoMatchesNeedsNoDropdownOptions() throws Exception {
    backend.answerJson(NO_MATCHES);
    backend.answerProblem(503, "SERVICE_UNAVAILABLE");

    mvc.perform(get(MATERIALS).param("query", "missing"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("materials", List.of()))
        .andExpect(model().attributeDoesNotExist("error"));
  }

  @Test
  void anUnavailableLoanerColumnKeepsTheShipList() throws Exception {
    backend.answerJson(NO_MATCHES);
    backend.answerProblem(503, "SERVICE_UNAVAILABLE");

    mvc.perform(get(SHIPS))
        .andExpect(status().isOk())
        .andExpect(model().attribute("loaners", ShipDataLoaners.UNAVAILABLE));
  }
}
