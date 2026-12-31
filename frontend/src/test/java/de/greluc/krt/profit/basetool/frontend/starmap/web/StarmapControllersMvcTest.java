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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import static de.greluc.krt.profit.basetool.frontend.starmap.web.StarmapFixtures.HURSTON;
import static de.greluc.krt.profit.basetool.frontend.starmap.web.StarmapFixtures.LORVILLE;
import static de.greluc.krt.profit.basetool.frontend.starmap.web.StarmapFixtures.MAX_MEASURING_POINTS;
import static de.greluc.krt.profit.basetool.frontend.starmap.web.StarmapFixtures.PYRO;
import static de.greluc.krt.profit.basetool.frontend.starmap.web.StarmapFixtures.STANTON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.observability.RequestLoggingFilter;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapEquipmentFact;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapStockCount;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapStockRow;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapTradeTerminal;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasurementRequest;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasurementResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasuringDrivesDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasuringShipsDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapOfferDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapOffersDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapPlaceDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapRedirectDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapShopDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapShopItemDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapShopsDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockPlacesDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockPlacesSectionDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapStockSectionDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapTradeDto;
import de.greluc.krt.profit.basetool.frontend.support.PageStylesheets;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.web.TradeRouteFeatureState;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.ShallowEtagHeaderFilter;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * MVC test of the starmap page and its reads (REQ-MAP-013, REQ-MAP-032, REQ-MAP-035): every
 * signed-in member opens it, a system loads on its own, and an unchanged one is answered without a
 * body.
 */
@SpringBootTest
class StarmapControllersMvcTest {

  private static final String SYSTEM = "/starmap/systems/{id}";
  private static final String BY_ID = "?id={id}";
  private static final String PLACES = "/starmap/places";
  private static final String BACKEND_PLACES = "/api/v1/starmap/places";
  private static final String BACKEND_MEASUREMENTS = "/api/v1/starmap/measurements";
  private static final String DRIVES = "/starmap/measurements/drives";
  private static final String STOCK_PLACES = "/starmap/matches/stock";
  private static final String OBJECT = "/starmap/objects" + BY_ID;
  private static final String REDIRECT = "/api/v1/starmap/redirects" + BY_ID;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @Autowired private TradeRouteFeatureState routeTool;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  /** The ETag filter with the scope it has in the running application. */
  @Autowired private FilterRegistrationBean<ShallowEtagHeaderFilter> etagFilter;

  /** Writes one line per request. */
  @Autowired private RequestLoggingFilter requestLog;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilter(etagFilter.getFilter(), etagFilter.getUrlPatterns().toArray(String[]::new))
            .apply(springSecurity())
            .build();
    when(backendApiClient.getCached(CachedCatalog.STARMAP, StarmapResponse.class))
        .thenReturn(StarmapFixtures.STARMAP);
  }

  @Test
  void aSignedOutRequestIsSentToTheLogin() throws Exception {
    mockMvc
        .perform(get("/starmap").accept(MediaType.TEXT_HTML))
        .andExpect(status().is3xxRedirection());
    mockMvc
        .perform(get(SYSTEM, STANTON).accept(MediaType.TEXT_HTML))
        .andExpect(status().is3xxRedirection());
  }

  @Test
  void everySignedInMemberOpensThePage() throws Exception {
    String page =
        mockMvc
            .perform(get("/starmap").with(oidcLogin()))
            .andExpect(status().isOk())
            .andExpect(view().name("starmap/starmap"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(page)
        .contains("map-page__panel--list", "map-page__stage", "map-page__grip")
        .contains("id=\"krt-map-landing\"")
        .contains("/css/kernel/starmap");
  }

  @ParameterizedTest
  @CsvSource({
    "de, Im Spiel drehen sich Planeten und Monde",
    "en, Planets and moons turn in the game"
  })
  void theMeasuringPanelSaysWhyADistanceIsApproximate(String language, String help)
      throws Exception {
    mockMvc
        .perform(get("/starmap").param("lang", language).with(oidcLogin()))
        .andExpect(content().string(containsString(help)));
  }

  @Test
  void theRouteViewIsThereBeforeThePageStarts() throws Exception {
    String page =
        mockMvc
            .perform(get("/starmap").with(oidcLogin()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(page)
        .contains("id=\"starmap-route\"", "id=\"starmap-route-title\"", "krtRouteI18n")
        .doesNotContain("data-ratings-enabled=")
        .contains("id=\"rating-report-modal\"")
        .containsSubsequence("src=\"/js/traderoute/starmap-route", "src=\"/js/starmap/starmap")
        .doesNotContain("??");
    assertThat(PageStylesheets.linkedCss(page))
        .as("the styles of the report dialog")
        .contains(".route-set {", ".rating-asks {", ".rating-ask > select {", ".rating-own {");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aMemberOpensTheMapWithTheCurrentRouteSwitch(boolean enabled) throws Exception {
    routeTool.evict();
    when(backendApiClient.get("/api/v1/trade-routes/state", TradeRouteStateResponse.class))
        .thenReturn(new TradeRouteStateResponse(enabled, 1, 1));

    try {
      mockMvc
          .perform(
              get("/starmap")
                  .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
          .andExpect(status().isOk())
          .andExpect(content().string(containsString("data-ratings-enabled=\"" + enabled + "\"")));
    } finally {
      routeTool.evict();
    }
  }

  @Test
  void aListLearnsWhichOfItsPlacesTheMapShows() throws Exception {
    mockMvc
        .perform(
            get("/starmap/shown")
                .param("id", LORVILLE.toString(), UUID.randomUUID().toString())
                .with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0]").value(LORVILLE.toString()));
    mockMvc
        .perform(
            get("/starmap/shown")
                .param(
                    "id",
                    Collections.nCopies(
                            StarmapDataController.SHOWN_PER_READ + 1, LORVILLE.toString())
                        .toArray(String[]::new))
                .with(oidcLogin()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void theOverviewNamesTheSystemsWithoutTheirObjects() throws Exception {
    mockMvc
        .perform(get("/starmap/overview").with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.systems.length()").value(2))
        .andExpect(jsonPath("$.systems[1].name").value("Stanton"))
        .andExpect(jsonPath("$.systems[1].checksum").value("decade"))
        .andExpect(jsonPath("$.systems[1].counts[0].count").value(4))
        .andExpect(jsonPath("$.systems[1].objects").doesNotExist())
        .andExpect(jsonPath("$.connections[0].firstSystemId").value(PYRO.toString()))
        .andExpect(jsonPath("$.maxMeasuringPoints").value(MAX_MEASURING_POINTS));
  }

  @Test
  void aSystemCarriesItsObjectsItsTonesAndItsChecksum() throws Exception {
    mockMvc
        .perform(get(SYSTEM, STANTON).with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache, private"))
        .andExpect(jsonPath("$.checksum").value("decade"))
        .andExpect(jsonPath("$.objects.length()").value(5))
        .andExpect(jsonPath("$.tones['" + HURSTON + "']").value("hurston"));
  }

  @Test
  void anUnchangedSystemIsAnsweredWithoutABody() throws Exception {
    mockMvc
        .perform(
            get(SYSTEM, STANTON).with(oidcLogin()).header(HttpHeaders.IF_NONE_MATCH, etag(STANTON)))
        .andExpect(status().isNotModified())
        .andExpect(content().string(""));
    mockMvc
        .perform(
            get(SYSTEM, STANTON).with(oidcLogin()).header(HttpHeaders.IF_NONE_MATCH, etag(PYRO)))
        .andExpect(status().isOk());
  }

  @Test
  void theEtagFollowsTheWholeAnswerAndNotTheChecksumAlone() throws Exception {
    String before = etag(STANTON);
    when(backendApiClient.getCached(CachedCatalog.STARMAP, StarmapResponse.class))
        .thenReturn(StarmapFixtures.withHurstonNamed("Crusader"));

    assertThat(before).startsWith("W/\"");
    assertThat(etag(STANTON)).isNotEqualTo(before);
  }

  private String etag(UUID system) throws Exception {
    return mockMvc
        .perform(get(SYSTEM, system).with(oidcLogin()))
        .andReturn()
        .getResponse()
        .getHeader(HttpHeaders.ETAG);
  }

  @Test
  void aLinkFindsItsObjectAlsoByAFormerId() throws Exception {
    UUID formerId = UUID.randomUUID();
    when(backendApiClient.get(REDIRECT, StarmapRedirectDto.class, formerId))
        .thenReturn(new StarmapRedirectDto(LORVILLE));

    for (UUID id : List.of(LORVILLE, formerId)) {
      mockMvc
          .perform(get(OBJECT, id).with(oidcLogin()))
          .andExpect(status().isOk())
          .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
          .andExpect(jsonPath("$.id").value(LORVILLE.toString()))
          .andExpect(jsonPath("$.systemId").value(STANTON.toString()));
    }
    mockMvc
        .perform(get(OBJECT, PYRO).with(oidcLogin()))
        .andExpect(jsonPath("$.systemId").value(PYRO.toString()));
  }

  @Test
  void aLinkToNothingIsNotFound() throws Exception {
    UUID unknown = UUID.randomUUID();
    UUID hidden = UUID.randomUUID();
    when(backendApiClient.get(REDIRECT, StarmapRedirectDto.class, unknown))
        .thenThrow(new BackendServiceException("missing", null, 404));
    when(backendApiClient.get(REDIRECT, StarmapRedirectDto.class, hidden))
        .thenReturn(new StarmapRedirectDto(UUID.randomUUID()));

    mockMvc.perform(get(OBJECT, unknown).with(oidcLogin())).andExpect(status().isNotFound());
    mockMvc.perform(get(OBJECT, hidden).with(oidcLogin())).andExpect(status().isNotFound());
    mockMvc
        .perform(get(OBJECT, LORVILLE).accept(MediaType.TEXT_HTML))
        .andExpect(status().is3xxRedirection());
  }

  @Test
  void thePageHearsOfTheCallersOwnShips() throws Exception {
    String caller = UUID.randomUUID().toString();

    mockMvc
        .perform(get("/starmap").with(oidcLogin().idToken(token -> token.subject(caller))))
        .andExpect(content().string(containsString("data-hangar-topic=\"hangar:" + caller + "\"")));
  }

  @Test
  void anUnknownSystemIsNotFound() throws Exception {
    mockMvc
        .perform(get(SYSTEM, UUID.randomUUID()).with(oidcLogin()))
        .andExpect(status().isNotFound());
  }

  @Test
  void aBackendFailureKeepsItsStatus() throws Exception {
    when(backendApiClient.getCached(CachedCatalog.STARMAP, StarmapResponse.class))
        .thenThrow(new BackendServiceException("down", null, 503));

    mockMvc
        .perform(get("/starmap/overview").with(oidcLogin()).accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isServiceUnavailable());
  }

  @Test
  void aMeasurementIsRelayedAndNotStored() throws Exception {
    MeasurementRequest request = new MeasurementRequest(List.of(LORVILLE, HURSTON), null, null);
    when(backendApiClient.post(BACKEND_MEASUREMENTS, request, MeasurementResponse.class))
        .thenReturn(new MeasurementResponse(List.of(), 2000.0, null, false, false, null));

    mockMvc
        .perform(measuring().with(oidcLogin()).with(csrf()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.metres").value(2000));
    mockMvc
        .perform(measuring().with(oidcLogin()).with(csrf().useInvalidToken()))
        .andExpect(status().isForbidden());
  }

  @Test
  void theShipsAndDrivesOfAMeasurementAreReadFresh() throws Exception {
    when(backendApiClient.get(BACKEND_MEASUREMENTS + "/ships", MeasuringShipsDto.class))
        .thenReturn(
            new MeasuringShipsDto(
                List.of(new MeasuringShipsDto.OwnShip(LORVILLE, HURSTON, null, "Gladius", null)),
                List.of()));
    when(backendApiClient.get(
            BACKEND_MEASUREMENTS + "/drives?shipTypeId={shipTypeId}",
            MeasuringDrivesDto.class,
            HURSTON))
        .thenReturn(
            new MeasuringDrivesDto(
                true,
                List.of(new MeasuringDrivesDto.OfferedDrive(LORVILLE, "Beacon", null, 1, true))));

    mockMvc
        .perform(get("/starmap/measurements/ships").with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.own[0].typeName").value("Gladius"));
    mockMvc
        .perform(get(DRIVES).queryParam("shipTypeId", HURSTON.toString()).with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.drives[0].factory").value(true));
  }

  @Test
  void aRefusedMeasurementKeepsItsReason() throws Exception {
    when(backendApiClient.post(
            eq(BACKEND_MEASUREMENTS),
            ArgumentMatchers.any(MeasurementRequest.class),
            eq(MeasurementResponse.class)))
        .thenThrow(
            new BackendServiceException(
                "refused", null, 400, "BAD_REQUEST", null, List.of(), "Unknown point"));

    mockMvc
        .perform(measuring().with(oidcLogin()).with(csrf()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Unknown point"));
  }

  /**
   * Builds the request the page sends to measure between two places.
   *
   * @return the request without a member
   */
  private static MockHttpServletRequestBuilder measuring() {
    return post("/starmap/measurements")
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON)
        .content("{\"points\":[\"" + LORVILLE + "\",\"" + HURSTON + "\"]}");
  }

  @Test
  void aPlaceIsReadFreshWithItsEquipment() throws Exception {
    when(backendApiClient.get(BACKEND_PLACES + BY_ID, StarmapPlaceDto.class, LORVILLE))
        .thenReturn(
            new StarmapPlaceDto(
                LORVILLE,
                "Lorville",
                null,
                true,
                true,
                null,
                "UEE",
                "Hurston Dynamics",
                "Hurston-Dynamik",
                null,
                null,
                List.of(new MapEquipmentFact("CLINIC", "UEX")),
                List.of(),
                List.of()));

    mockMvc
        .perform(get(PLACES + BY_ID, LORVILLE).with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.name").value("Lorville"))
        .andExpect(jsonPath("$.inGame").value(true))
        .andExpect(jsonPath("$.armistice").value(true))
        .andExpect(jsonPath("$.jurisdiction").value("Hurston Dynamics"))
        .andExpect(jsonPath("$.jurisdictionDe").value("Hurston-Dynamik"))
        .andExpect(jsonPath("$.equipment[0].equipment").value("CLINIC"))
        .andExpect(jsonPath("$.equipment[0].origin").value("UEX"));
    mockMvc
        .perform(get(PLACES + BY_ID, LORVILLE).accept(MediaType.TEXT_HTML))
        .andExpect(status().is3xxRedirection());
  }

  @Test
  void thePricesOfAPlaceAreReadFresh() throws Exception {
    when(backendApiClient.get(BACKEND_PLACES + "/trade" + BY_ID, StarmapTradeDto.class, LORVILLE))
        .thenReturn(
            new StarmapTradeDto(
                List.of(new MapTradeTerminal(HURSTON, "TDD", true, false, false, 32, List.of()))));

    mockMvc
        .perform(get(PLACES + "/trade" + BY_ID, LORVILLE).with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.terminals[0].largestBox").value(32));
  }

  @Test
  void theShopsOfAPlaceAreReadFresh() throws Exception {
    when(backendApiClient.get(BACKEND_PLACES + "/shops" + BY_ID, StarmapShopsDto.class, LORVILLE))
        .thenReturn(
            new StarmapShopsDto(
                List.of(new StarmapShopDto(HURSTON, "Arms desk", "ARMOR", "ITEM", 1_000, 1))));

    mockMvc
        .perform(get(PLACES + "/shops" + BY_ID, LORVILLE).with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.shops[0].itemCount").value(1_000));
  }

  @Test
  void theItemsOfAShopAreReadByPageAndSearch() throws Exception {
    when(backendApiClient.get(
            eq(
                BACKEND_PLACES
                    + "/shops/items?id={id}&shopId={shopId}&query={query}&page={page}&size={size}"),
            ArgumentMatchers.<ParameterizedTypeReference<PageResponse<StarmapShopItemDto>>>any(),
            eq(LORVILLE),
            eq(HURSTON),
            eq("a+b"),
            eq(2),
            eq(50)))
        .thenReturn(
            new PageResponse<>(
                List.of(new StarmapShopItemDto(HURSTON, "Rifle", null, 5.0, null, null, true)),
                2,
                50,
                101,
                3,
                List.of()));

    mockMvc
        .perform(
            get(PLACES + "/shops/items")
                .param("id", LORVILLE.toString())
                .param("shopId", HURSTON.toString())
                .param("query", "a+b")
                .param("page", "2")
                .with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(101))
        .andExpect(jsonPath("$.content[0].old").value(true));
  }

  @Test
  void theStockOfAPlaceIsReadFreshAndPageByPage() throws Exception {
    MapStockRow gold = new MapStockRow("Gold", null, null, 150.0, "SCU", 100.0, "IRI", null, null);
    StarmapStockSectionDto section =
        new StarmapStockSectionDto("UNIT_LAGER", "UNIT", true, 3, 21, List.of(gold));
    when(backendApiClient.get(BACKEND_PLACES + "/stock" + BY_ID, StarmapStockDto.class, LORVILLE))
        .thenReturn(new StarmapStockDto(3, List.of(section)));
    when(backendApiClient.get(
            BACKEND_PLACES + "/stock/{section}?id={id}&page={page}",
            StarmapStockSectionDto.class,
            "UNIT_LAGER",
            LORVILLE,
            1))
        .thenReturn(section);

    mockMvc
        .perform(get(PLACES + "/stock" + BY_ID, LORVILLE).with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.sections[0].rows[0].ownAmount").value(100.0));
    mockMvc
        .perform(
            get(PLACES + "/stock/UNIT_LAGER" + BY_ID, LORVILLE)
                .param("page", "1")
                .with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.totalRows").value(21));
  }

  @Test
  void thePlacesWithStockAreReadFresh() throws Exception {
    String backendPath = "/api/v1/starmap/matches/stock?block={block}";
    when(backendApiClient.get(backendPath, StarmapStockPlacesDto.class, "OWN"))
        .thenReturn(
            new StarmapStockPlacesDto(
                List.of(
                    new StarmapStockPlacesSectionDto(
                        "OWN_LAGER", List.of(new MapStockCount(LORVILLE, 3))))));
    when(backendApiClient.get(backendPath, StarmapStockPlacesDto.class, "UNIT"))
        .thenThrow(new BackendServiceException("too many", overTheBudget(), 429));

    mockMvc
        .perform(get(STOCK_PLACES).param("block", "OWN").with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.sections[0].places[0].placeId").value(LORVILLE.toString()))
        .andExpect(jsonPath("$.sections[0].places[0].entries").value(3));
    mockMvc
        .perform(
            get(STOCK_PLACES)
                .param("block", "UNIT")
                .accept(MediaType.APPLICATION_JSON)
                .with(oidcLogin()))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"));
    mockMvc
        .perform(get(STOCK_PLACES).param("block", "OWN").accept(MediaType.TEXT_HTML))
        .andExpect(status().is3xxRedirection());
  }

  @Test
  void theOffersOfAGoodAreReadFresh() throws Exception {
    StarmapOffersDto offers =
        new StarmapOffersDto(
            "Gold",
            null,
            List.of(
                new StarmapOfferDto(
                    LORVILLE, new BigDecimal("12.5"), new BigDecimal("14"), null, "EXPIRED")));
    when(backendApiClient.get(
            "/api/v1/starmap/matches/commodity?id={id}&side={side}",
            StarmapOffersDto.class,
            LORVILLE,
            "SELL"))
        .thenReturn(offers);
    when(backendApiClient.get(
            "/api/v1/starmap/matches/item?id={id}", StarmapOffersDto.class, LORVILLE))
        .thenThrow(new BackendServiceException("gone", null, 404));

    mockMvc
        .perform(
            get("/starmap/matches/commodity")
                .param("id", LORVILLE.toString())
                .param("side", "SELL")
                .with(oidcLogin()))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.offers[0].price").value(12.5))
        .andExpect(jsonPath("$.offers[0].lastPrice").value(14));
    mockMvc
        .perform(
            get("/starmap/matches/item")
                .param("id", LORVILLE.toString())
                .accept(MediaType.APPLICATION_JSON)
                .with(oidcLogin()))
        .andExpect(status().isNotFound());
  }

  @Test
  void aPlaceTheBackendDoesNotKnowIsNotFound() throws Exception {
    when(backendApiClient.get(BACKEND_PLACES + BY_ID, StarmapPlaceDto.class, LORVILLE))
        .thenThrow(new BackendServiceException("missing", null, 404));

    mockMvc
        .perform(get(PLACES + BY_ID, LORVILLE).with(oidcLogin()))
        .andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/starmap/objects",
        "/starmap/places",
        "/starmap/places/trade",
        "/starmap/places/shops",
        "/starmap/places/shops/items",
        "/starmap/places/stock",
        "/starmap/places/stock/UNIT_LAGER",
        "/starmap/matches/commodity",
        "/starmap/matches/item",
        DRIVES
      })
  void theLogOfAReadNamesNoPlaceGoodOrShipType(String address) throws Exception {
    MockMvc logged =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilter(requestLog)
            .apply(springSecurity())
            .build();
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    Logger requests = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
    Level level = requests.getLevel();
    requests.setLevel(Level.INFO);
    ListAppender<ILoggingEvent> lines = new ListAppender<>();
    lines.start();
    root.addAppender(lines);
    int status;
    try {
      status =
          logged
              .perform(
                  get(address)
                      .queryParam("id", LORVILLE.toString())
                      .queryParam("shopId", HURSTON.toString())
                      .queryParam("side", "SELL")
                      .queryParam("shipTypeId", HURSTON.toString())
                      .with(oidcLogin()))
              .andReturn()
              .getResponse()
              .getStatus();
    } finally {
      root.detachAppender(lines);
      requests.setLevel(level);
    }

    assertThat(status).as("the address is served").isNotIn(400, 404);
    assertThat(lines.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .anyMatch(line -> line.contains("GET " + address + " "))
        .noneMatch(line -> line.contains(LORVILLE.toString()))
        .noneMatch(line -> line.contains(HURSTON.toString()));
  }

  @Test
  void aMissingStarmapIsAFailureNotAnEmptyMap() throws Exception {
    when(backendApiClient.getCached(CachedCatalog.STARMAP, StarmapResponse.class)).thenReturn(null);

    mockMvc
        .perform(get("/starmap/overview").with(oidcLogin()).accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadGateway());
  }

  /** The backend's refusal of a read over the budget. */
  private static WebClientResponseException overTheBudget() {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, "42");
    return WebClientResponseException.create(429, "Too Many Requests", headers, new byte[0], null);
  }
}
