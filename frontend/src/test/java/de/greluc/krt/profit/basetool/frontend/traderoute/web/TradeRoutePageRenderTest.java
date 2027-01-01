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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.model.OrgUnitReferenceDto;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightHistoryLine;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteReach;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteTarget;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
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
  private static final int FLIGHT_LIMIT = 40;
  private static final UUID ROUTE = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID UNIT = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final OrgUnitReferenceDto ALPHA =
      new OrgUnitReferenceDto(UNIT, "Alpha", "ALP", "SQUADRON");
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
  void onlyThePlannerStartsItsReadsBeforeTheSharedModules() throws Exception {
    String choices = "src=\"/js/traderoute/planner-choices";
    assertThat(page("/trade-routes"))
        .containsOnlyOnce(choices)
        .containsSubsequence(
            "src=\"/js/kernel/krt-client-error",
            "type=\"importmap\"",
            choices,
            "src=\"/js/kernel/krt-html",
            "src=\"/js/traderoute/trade-routes-planner");
    stored(List.of(), List.of());
    assertThat(page("/trade-routes/routes")).doesNotContain(choices);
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
        .contains("id=\"route-share-banned\" hidden")
        .contains("id=\"route-open-modal\"")
        .contains("id=\"route-times-modal\"")
        .contains("krtRouteI18n")
        .contains("id=\"krt-map-station\"", "/css/kernel/starmap")
        .doesNotContain("??");
  }

  @Test
  void aMembersPageCarriesTheBarOfTheirFlightInItsHeader() throws Exception {
    String page = pageOf("ROLE_KRT_MEMBER", "/impressum");

    assertThat(header(page))
        .containsOnlyOnce("<section id=\"flight-bar\"")
        .contains("data-live-sync-topic=\"traderoutes:" + ROUTE + "\"")
        .containsPattern("<script nonce=\"[^\"]+\">\\s*window\\.krtFlightBarI18n")
        .containsPattern("src=\"/js/traderoute/flight-bar[^\"]*\\.js\" nonce=\"[^\"]+\"")
        .contains("href=\"/trade-routes#flight\"")
        .doesNotContain("??");
    assertThat(page).contains("\"/js/traderoute/flight-store.js\":");
  }

  @Test
  void aPageWithoutTheBarHasNoByteOfItInItsHeader() throws Exception {
    switched(false);
    assertThat(header(pageOf("ROLE_KRT_MEMBER", "/impressum"))).endsWith("</nav>\n</header>");

    switched(true);
    assertThat(header(pageOf("ROLE_GUEST", "/impressum"))).endsWith("</nav>\n</header>");
  }

  @Test
  void theSavedRoutesShowTheirRowTheirActionsAndTheFreePlaces() throws Exception {
    stored(List.of(saved("Morgenrunde", null)), List.of());

    assertThat(page("/trade-routes/routes"))
        .contains("href=\"/trade-routes?saved=" + ROUTE + "\"")
        .contains("href=\"/starmap?savedRoute=" + ROUTE + "\"")
        .contains("Morgenrunde")
        .contains("1 von 2")
        .contains("\u2248\u00a04.000")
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
  void theListsShowWhatARouteEarnsAnHourExpectedAndCautiously() throws Exception {
    stored(List.of(saved("Morgenrunde", null)), List.of());
    unitRoutes(List.of(unitRoute("Ada", true, true)), 12);

    assertThat(page("/trade-routes/routes"))
        .contains("\u2248\u00a04.000", ">vorsichtig \u2248\u00a03.800<")
        .doesNotContain("cell-sub text-warning");
    assertThat(page("/trade-routes/routes?tab=unit")).contains(">vorsichtig \u2248\u00a03.800<");
  }

  @Test
  void aCautiousLossIsMarkedAndTheSameFigureIsNotRepeated() throws Exception {
    stored(List.of(saved("Knapp", null, "-200"), saved("Ohne Aufschlag", null, "4000")), List.of());

    assertThat(page("/trade-routes/routes"))
        .containsOnlyOnce(">vorsichtig ")
        .contains("<span class=\"cell-sub text-warning\">vorsichtig \u2248\u00a0-200</span>");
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
  void theEndedFlightsShowTheirOutcomeAndWhatTheMemberCanDo() throws Exception {
    stored(List.of(), List.of());
    ended(List.of(endedFlight("FINISHED"), endedFlight("ABANDONED"), endedFlight("EXPIRED")));

    assertThat(page("/trade-routes/routes?tab=flights"))
        .contains("3 von " + FLIGHT_LIMIT)
        .contains("abgeschlossen", "abgebrochen an Stopp 2", "abgelaufen an Stopp 2")
        .contains("Einheitsroute", "geplant 1.000")
        .contains("href=\"/trade-routes?flown=" + ROUTE + "\"")
        .contains("data-route-row=\"save-flight\"")
        .contains("data-route-row=\"delete-flight\"")
        .contains("id=\"flight-entry-modal\"", "id=\"route-save-modal\"")
        .doesNotContain("??");
    assertThat(page("/trade-routes?flown=" + ROUTE))
        .contains("data-flown-flight=\"" + ROUTE + "\"");
  }

  @Test
  void eachTabShowsHowManyRoutesItHolds() throws Exception {
    stored(List.of(saved("Morgenrunde", null)), List.of(shared(), shared(), shared(), shared()));
    unitRoutes(List.of(unitRoute("Ada", true, true), unitRoute(null, false, false)), 12);
    ended(List.of(endedFlight("FINISHED"), endedFlight("ABANDONED"), endedFlight("EXPIRED")));

    String page = page("/trade-routes/routes");

    assertThat(Pattern.compile("class=\"tab-count\">([^<]*)<").matcher(page).results())
        .extracting(count -> count.group(1))
        .containsExactly("1/" + LIMIT, "2", "4", "3");
  }

  @Test
  void emptyListsExplainThemselves() throws Exception {
    stored(List.of(), List.of());

    assertThat(page("/trade-routes/routes")).contains("empty-state").doesNotContain("??");
    for (String tab : List.of("shared", "flights")) {
      assertThat(page("/trade-routes/routes?tab=" + tab))
          .as(tab)
          .contains("empty-state")
          .doesNotContain("??");
    }
  }

  @Test
  void aSharedRouteHandsItsCodeToThePage() throws Exception {
    assertThat(page("/trade-routes/code/R7KQ2M9XPD"))
        .contains("id=\"route-stored\"")
        .contains("data-code=\"R7KQ2M9XPD\"")
        .contains("id=\"route-unknown\"")
        .doesNotContain("??");
  }

  @Test
  void aUnitRouteOffersEveryReaderACopyAndOnlyItsManagersTheRest() throws Exception {
    unitRoutes(List.of(unitRoute("Ada", true, true)), 12);

    assertThat(page("/trade-routes/routes?tab=unit"))
        .contains("href=\"/trade-routes/unit/" + ROUTE + "\"")
        .contains("\u2248\u00a04.000")
        .contains("href=\"/trade-routes/unit/" + ROUTE + "#save\"")
        .contains("href=\"/trade-routes/unit/" + ROUTE + "#share\"")
        .contains("data-unit-topics=\"traderoutes-unit:" + UNIT + "\"")
        .contains("Ada (du)")
        .contains("12 von 100")
        .contains("data-unit-id=\"" + UNIT + "\"")
        .contains("data-kind=\"unit\"")
        .contains("data-route-row=\"rename\"")
        .contains("data-route-row=\"delete\"")
        .doesNotContain("??");

    unitRoutes(List.of(unitRoute(null, false, false)), 12);

    assertThat(page("/trade-routes/routes?tab=unit&fragment=results"))
        .contains("ehemaliges Mitglied")
        .contains("#save\"", "#share\"")
        .contains("href=\"/starmap?unitRoute=" + ROUTE + "\"")
        .doesNotContain("data-route-row=\"rename\"")
        .doesNotContain("data-route-row=\"delete\"")
        .doesNotContain("??");
  }

  @Test
  void whoReadsEveryUnitListensInTheOneRoomOfAllUnits() throws Exception {
    unitRoutes(List.of(unitRoute("Ada", false, true)), 12);
    when(backendApiClient.get("/api/v1/trade-routes/unit/reach", UnitRouteReach.class))
        .thenReturn(new UnitRouteReach(true));

    assertThat(page("/trade-routes/routes?tab=unit"))
        .contains("data-unit-topics=\"traderoutes-units\"")
        .doesNotContain("traderoutes-unit:");
  }

  @Test
  void aUnitRouteHandsItsIdToThePageAndAsksForNoCode() throws Exception {
    assertThat(page("/trade-routes/unit/" + ROUTE))
        .contains("data-unit-route=\"" + ROUTE + "\"")
        .contains("id=\"krt-map-station\"", "/css/kernel/starmap")
        .contains("id=\"route-share-modal\"")
        .doesNotContain("id=\"route-other-code\"")
        .doesNotContain("??");
  }

  @Test
  void theStopRatingsShowTheirPlacesOrTheOwnReports() throws Exception {
    assertThat(page("/trade-routes/ratings"))
        .contains("id=\"rating-page\"")
        .contains("id=\"rating-places\"")
        .doesNotContain("id=\"rating-reports\"")
        .doesNotContain("??");
    assertThat(page("/trade-routes/ratings?tab=mine"))
        .contains("id=\"rating-reports\"")
        .doesNotContain("id=\"rating-places\"")
        .doesNotContain("??");
  }

  @Test
  void theConfirmationOfAReportSaysWhenTheSharedValueShows() throws Exception {
    String path = "/trade-routes/ratings/places/" + ROUTE;

    assertThat(page(path))
        .contains("{0} Meldung gespeichert. Den gemeinsamen Wert siehst du, sobald genug")
        .contains("Noch zu wenige Meldungen")
        .doesNotContain("keine Meldungen");
    assertThat(page(path, Locale.ENGLISH))
        .contains("{0} report saved. You see the shared value once enough")
        .contains("Too few reports yet");
  }

  @Test
  void onlyAnAdminsPlacePageOffersTheReset() throws Exception {
    String path = "/trade-routes/ratings/places/" + ROUTE;

    assertThat(page(path))
        .contains("data-place=\"" + ROUTE + "\"")
        .contains("id=\"rating-report-modal\"")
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
    ended(List.of(endedFlight("EXPIRED")));

    for (String path :
        List.of(
            "/trade-routes",
            "/trade-routes/routes",
            "/trade-routes/routes?tab=shared",
            "/trade-routes/routes?tab=unit",
            "/trade-routes/routes?tab=flights",
            "/trade-routes/unit/" + ROUTE,
            "/trade-routes/code/R7KQ2M9XPD",
            "/trade-routes/ratings",
            "/trade-routes/ratings?tab=mine",
            "/trade-routes/ratings/places/" + ROUTE)) {
      assertThat(page(path, Locale.ENGLISH))
          .as(path)
          .contains("<html lang=\"en\">")
          .doesNotContain("??");
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/trade-routes",
        "/trade-routes/routes",
        "/trade-routes/unit/00000000-0000-0000-0000-000000000001",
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

  @Test
  void theNavigationOfAnotherPageNamesTheToolOnlyWhileItIsOn() throws Exception {
    assertThat(page("/impressum"))
        .contains("href=\"/missions\"")
        .contains("href=\"/trade-routes\"")
        .contains("href=\"/trade-routes/routes\"")
        .contains("href=\"/trade-routes/ratings\"");

    switched(false);

    assertThat(page("/impressum"))
        .contains("href=\"/missions\"")
        .doesNotContain("href=\"/trade-routes");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/trade-routes",
        "/trade-routes/routes",
        "/trade-routes/unit/00000000-0000-0000-0000-000000000001",
        "/trade-routes/code/R7KQ2M9XPD",
        "/trade-routes/ratings",
        "/trade-routes/ratings/places/00000000-0000-0000-0000-000000000001"
      })
  @WithMockUser(roles = "GUEST")
  void aGuestReachesNoPage(String path) throws Exception {
    mockMvc.perform(get(path)).andExpect(status().isForbidden());
  }

  @ParameterizedTest
  @ValueSource(strings = {"/trade-routes", "/trade-routes/routes", "/trade-routes/code/R7KQ2M9XPD"})
  void whileNobodyKnowsTheSwitchAPageShowsTheOutage(String path) throws Exception {
    featureState.evict();
    when(backendApiClient.get(eq("/api/v1/trade-routes/state"), anyClass()))
        .thenThrow(new BackendServiceException("down", null, 503));

    mockMvc
        .perform(get(path).locale(Locale.GERMAN))
        .andExpect(status().isServiceUnavailable())
        .andExpect(result ->
            assertThat(result.getResponse().getContentAsString())
                .doesNotContain("nicht eingeschaltet", "id=\"route-"));
  }

  private void switched(boolean on) {
    featureState.evict();
    when(backendApiClient.get(eq("/api/v1/trade-routes/state"), anyClass()))
        .thenReturn(new TradeRouteStateResponse(on, LIMIT, FLIGHT_LIMIT));
  }

  private void stored(List<SavedRouteSummary> saved, List<SharedRouteSummary> shared) {
    when(backendApiClient.get(eq("/api/v1/trade-routes/saved"), anyTypeRef())).thenReturn(saved);
    when(backendApiClient.get(eq("/api/v1/trade-routes/shared"), anyTypeRef())).thenReturn(shared);
  }

  private void ended(List<FlightHistoryLine> flights) {
    when(backendApiClient.get(eq("/api/v1/trade-routes/flight-history"), anyTypeRef()))
        .thenReturn(flights);
  }

  private static @NotNull FlightHistoryLine endedFlight(@NotNull String outcome) {
    return new FlightHistoryLine(
        ROUTE,
        "Lorville - Area18",
        "UNIT",
        outcome,
        2,
        3,
        1,
        BigDecimal.valueOf(900),
        BigDecimal.valueOf(1_000),
        OPENED);
  }

  private void unitRoutes(List<UnitRouteSummary> routes, int kept) {
    when(backendApiClient.get(eq("/api/v1/trade-routes/unit"), anyTypeRef())).thenReturn(routes);
    when(backendApiClient.get("/api/v1/trade-routes/unit/reach", UnitRouteReach.class))
        .thenReturn(new UnitRouteReach(false));
    when(backendApiClient.get(eq("/api/v1/trade-routes/unit/targets"), anyTypeRef()))
        .thenReturn(List.of(new UnitRouteTarget(ALPHA, kept, 100)));
  }

  private static @NotNull UnitRouteSummary unitRoute(
      @Nullable String contributor, boolean own, boolean manageable) {
    return new UnitRouteSummary(
        ROUTE,
        ALPHA,
        contributor,
        own,
        manageable,
        "Morgenrunde",
        null,
        "Lorville - Area18",
        2,
        1,
        BigDecimal.valueOf(1_000),
        900.0,
        BigDecimal.valueOf(4_000),
        BigDecimal.valueOf(950),
        BigDecimal.valueOf(3_800),
        3,
        4,
        OPENED);
  }

  private static @NotNull SavedRouteSummary saved(@NotNull String name, @Nullable String lastOpen) {
    return saved(name, lastOpen, "3800");
  }

  private static @NotNull SavedRouteSummary saved(
      @NotNull String name, @Nullable String lastOpen, @NotNull String cautiousPerHour) {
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
        BigDecimal.valueOf(950),
        new BigDecimal(cautiousPerHour),
        3,
        4,
        OPENED,
        OPENED,
        lastOpen,
        OPENED);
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
        BigDecimal.valueOf(950),
        BigDecimal.valueOf(3_800),
        OPENED);
  }

  private static String header(String page) {
    int start = page.indexOf("<header>");
    return page.substring(start, page.indexOf("</header>", start) + "</header>".length());
  }

  private String pageOf(String role, String path) throws Exception {
    return mockMvc
        .perform(
            get(path)
                .with(
                    oidcLogin()
                        .idToken(token -> token.subject(ROUTE.toString()))
                        .authorities(new SimpleGrantedAuthority(role))))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private String page(String path) throws Exception {
    return page(path, Locale.GERMAN);
  }

  private String page(String path, Locale locale) throws Exception {
    return mockMvc
        .perform(get(path).param("lang", locale.getLanguage()))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
