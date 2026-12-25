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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyClass;
import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The pages of the route tool: planner, "Routen", a shared route and the stop ratings
 * (REQ-TRADE-072, REQ-TRADE-107, REQ-TRADE-108, REQ-TRADE-120, REQ-TRADE-129, REQ-TRADE-168).
 */
@SpringBootTest
@WithMockUser(roles = "KRT_MEMBER")
class TradeRoutePageRenderTest {

  private static final int LIMIT = 2;
  private static final UUID ROUTE = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant OPENED = Instant.parse("2954-06-15T12:00:00Z");

  @Autowired private WebApplicationContext context;
  @Autowired private TradeRouteFeatureState featureState;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    switched(true);
  }

  @Test
  void thePlannerCarriesItsFormItsDialogsAndTheRouteToOpen() throws Exception {
    String page = page("/trade-routes?saved=" + ROUTE);

    assertThat(page)
        .contains("id=\"route-planner\"")
        .contains("data-saved-route=\"" + ROUTE + "\"")
        .contains("id=\"route-request\"")
        .contains("id=\"route-search\"")
        .contains("id=\"route-save-modal\"")
        .contains("id=\"route-share-modal\"")
        .contains("id=\"route-open-modal\"")
        .contains("id=\"route-times-modal\"")
        .contains("krtRouteI18n")
        .doesNotContain("??");
  }

  @Test
  void theSavedRoutesShowTheirRowTheirActionsAndTheFreePlaces() throws Exception {
    stored(List.of(saved("Morgenrunde", null)), List.of());

    assertThat(page("/trade-routes/routes"))
        .contains("href=\"/trade-routes?saved=" + ROUTE + "\"")
        .contains("Morgenrunde")
        .contains("1 von 2")
        .contains("data-route-row=\"share\"")
        .contains("data-route-row=\"rename\"")
        .contains("data-route-row=\"delete\"")
        .contains("data-label-version=\"3\"")
        .contains("data-content-version=\"4\"")
        .contains("id=\"route-rename-modal\"")
        .doesNotContain("chip--warning")
        .doesNotContain("??");
  }

  @Test
  void aRouteThatDidNotComputeAtItsLastOpeningIsMarked() throws Exception {
    stored(List.of(saved("Alt", "NOT_COMPUTABLE")), List.of());

    assertThat(page("/trade-routes/routes")).contains("chip--warning").doesNotContain("??");
  }

  @Test
  void withEveryPlaceTakenTheListSaysSo() throws Exception {
    stored(
        IntStream.range(0, LIMIT).mapToObj(index -> saved("Route " + index, null)).toList(),
        List.of());

    assertThat(page("/trade-routes/routes")).contains("alert-warning").doesNotContain("??");
  }

  @Test
  void theSharedRoutesShowTheirCodeAndWhatTheMemberCanDo() throws Exception {
    stored(List.of(), List.of(shared()));

    assertThat(page("/trade-routes/routes?tab=shared&fragment=results"))
        .contains("href=\"/trade-routes/code/R7KQ2M9XPD\"")
        .contains("data-share-code=\"R7KQ2M9XPD\"")
        .contains("data-route-row=\"copy-link\"")
        .contains("data-route-row=\"copy-code\"")
        .contains("data-route-row=\"revoke\"")
        .doesNotContain("<html")
        .doesNotContain("??");
  }

  @Test
  void emptyListsExplainThemselves() throws Exception {
    stored(List.of(), List.of());

    assertThat(page("/trade-routes/routes")).contains("empty-state").doesNotContain("??");
    assertThat(page("/trade-routes/routes?tab=shared"))
        .contains("empty-state")
        .doesNotContain("??");
  }

  @Test
  void aSharedRouteHandsItsCodeToThePage() throws Exception {
    assertThat(page("/trade-routes/code/R7KQ2M9XPD"))
        .contains("id=\"route-shared\"")
        .contains("data-code=\"R7KQ2M9XPD\"")
        .contains("id=\"route-unknown\"")
        .doesNotContain("??");
  }

  @Test
  void theStopRatingsShowTheirPlacesOrTheOwnReports() throws Exception {
    assertThat(page("/trade-routes/ratings"))
        .contains("id=\"rating-page\"")
        .contains("id=\"rating-places\"")
        .doesNotContain("id=\"rating-reports\"")
        .contains("id=\"rating-report-modal\"")
        .doesNotContain("??");
    assertThat(page("/trade-routes/ratings?tab=mine"))
        .contains("id=\"rating-reports\"")
        .doesNotContain("id=\"rating-places\"")
        .doesNotContain("??");
  }

  @Test
  void onlyAnAdminsPlacePageOffersTheReset() throws Exception {
    String path = "/trade-routes/ratings/places/" + ROUTE;

    assertThat(page(path))
        .contains("data-place=\"" + ROUTE + "\"")
        .contains("data-admin=\"false\"")
        .doesNotContain("??");
    assertThat(
            mockMvc
                .perform(get(path).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .contains("data-admin=\"true\"");
  }

  @Test
  void everyPageRendersInEnglish() throws Exception {
    stored(List.of(saved("Morning", "NOT_COMPUTABLE")), List.of(shared()));

    for (String path :
        List.of(
            "/trade-routes",
            "/trade-routes/routes",
            "/trade-routes/routes?tab=shared",
            "/trade-routes/code/R7KQ2M9XPD",
            "/trade-routes/ratings",
            "/trade-routes/ratings?tab=mine",
            "/trade-routes/ratings/places/" + ROUTE)) {
      assertThat(page(path, Locale.ENGLISH)).as(path).doesNotContain("??");
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/trade-routes",
        "/trade-routes/routes",
        "/trade-routes/code/R7KQ2M9XPD",
        "/trade-routes/ratings",
        "/trade-routes/ratings/places/00000000-0000-0000-0000-000000000001"
      })
  void whileTheToolIsOffEveryPageIsA404WithTheReason(String path) throws Exception {
    switched(false);

    mockMvc
        .perform(get(path).locale(Locale.GERMAN))
        .andExpect(status().isNotFound())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .contains("Der Routenplaner ist derzeit nicht eingeschaltet.")
                .doesNotContain("id=\"route-", "id=\"rating-")
                .doesNotContain("??"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/trade-routes",
        "/trade-routes/routes",
        "/trade-routes/code/R7KQ2M9XPD",
        "/trade-routes/ratings",
        "/trade-routes/ratings/places/00000000-0000-0000-0000-000000000001"
      })
  @WithMockUser(roles = "GUEST")
  void aGuestReachesNoPage(String path) throws Exception {
    mockMvc.perform(get(path)).andExpect(status().isForbidden());
  }

  private void switched(boolean on) {
    featureState.evict();
    when(backendApiClient.get(eq("/api/v1/trade-routes/state"), anyClass()))
        .thenReturn(new TradeRouteStateResponse(on, LIMIT));
  }

  private void stored(List<SavedRouteSummary> saved, List<SharedRouteSummary> shared) {
    when(backendApiClient.get(eq("/api/v1/trade-routes/saved"), anyTypeRef())).thenReturn(saved);
    when(backendApiClient.get(eq("/api/v1/trade-routes/shared"), anyTypeRef())).thenReturn(shared);
  }

  private static @NotNull SavedRouteSummary saved(@NotNull String name, @Nullable String lastOpen) {
    return new SavedRouteSummary(
        ROUTE,
        name,
        null,
        "Lorville - Area18",
        2,
        1,
        BigDecimal.valueOf(1_000),
        900.0,
        BigDecimal.valueOf(4_000),
        3,
        4,
        OPENED,
        OPENED,
        lastOpen);
  }

  private static @NotNull SharedRouteSummary shared() {
    return new SharedRouteSummary(
        ROUTE,
        "Morgenrunde",
        "R7KQ2M9XPD",
        "Lorville - Area18",
        2,
        1,
        BigDecimal.valueOf(1_000),
        900.0,
        BigDecimal.valueOf(4_000),
        OPENED);
  }

  private String page(String path) throws Exception {
    return page(path, Locale.GERMAN);
  }

  private String page(String path, Locale locale) throws Exception {
    return mockMvc
        .perform(get(path).locale(locale))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
