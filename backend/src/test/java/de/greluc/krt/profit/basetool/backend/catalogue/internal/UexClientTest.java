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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceRangeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexJumpPointDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexOrbitDistanceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexRefineryYieldDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexStarSystemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexVehicleDto;
import de.greluc.krt.profit.basetool.backend.platform.api.RestClientConfig;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

/**
 * Unit tests for {@link UexClient} against a {@link MockWebServer}: parsed happy path, empty-list
 * fallback on server errors, and empty-list result for an empty body, with each endpoint URI
 * pinned.
 */
class UexClientTest {

  private MockWebServer server;
  private UexProperties properties;
  private UexClient client;
  private SimpleMeterRegistry meterRegistry;
  private final SyncRunProgress progress = new SyncRunProgress();

  @BeforeEach
  void setUp() throws Exception {
    server = new MockWebServer();
    server.start();

    properties =
        BoundProperties.bind(
            UexProperties.class,
            Map.of("api-url", server.url("/").toString(), "retry-delay-millis", "1"));

    meterRegistry = new SimpleMeterRegistry();
    client = clientFor(properties);
  }

  /**
   * Builds and initialises a client over the unfiltered local builder and this test's registry.
   *
   * @param uexProperties the configuration the client reads
   * @return the initialised client
   */
  private UexClient clientFor(UexProperties uexProperties) {
    UexClient built =
        new UexClient(
            new RestClientConfig().restClientBuilder(ObservationRegistry.NOOP),
            uexProperties,
            meterRegistry,
            progress);
    built.initClient();
    return built;
  }

  @AfterEach
  void tearDown() throws Exception {
    server.shutdown();
  }

  /**
   * A UEX fetch records the {@code http.client.requests} observation with its default key values
   * (REQ-OBS-009).
   *
   * @throws Exception if the client cannot be built
   */
  @Test
  void fetch_recordsTheHttpClientRequestsObservation() throws Exception {
    SimpleMeterRegistry observed = new SimpleMeterRegistry();
    ObservationRegistry observationRegistry = ObservationRegistry.create();
    observationRegistry
        .observationConfig()
        .observationHandler(
            DefaultMeterObservationHandler.builder(observed)
                .includeActiveObservationLongTaskTimer(true)
                .build());
    UexClient observedClient =
        new UexClient(
            new RestClientConfig().restClientBuilder(observationRegistry),
            properties,
            meterRegistry,
            new SyncRunProgress());
    observedClient.initClient();
    server.enqueue(
        new MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("{\"status\":\"ok\",\"data\":[]}"));

    observedClient.getCommodities();

    Timer timer =
        observed
            .find("http.client.requests")
            .tag("method", "GET")
            .tag("status", "200")
            .tag("outcome", "SUCCESS")
            .tag("client.name", server.getHostName())
            .timer();
    assertNotNull(timer, "the UEX fetch must be observed as http.client.requests");
    assertEquals(1, timer.count());
    assertNotNull(timer.getId().getTag("uri"), "the uri key value must stay on the metric");
  }

  /**
   * A body past {@link UexClient#MAX_RESPONSE_BYTES} fails into the counted empty-result fallback
   * instead of a partial parse.
   */
  @Test
  void getCommodities_bodyPastTheSizeCap_failsIntoTheCountedFallback() {
    String filler = "x".repeat((int) UexClient.MAX_RESPONSE_BYTES);
    server.enqueue(
        new MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("{\"status\":\"ok\",\"data\":[{\"id\":1,\"name\":\"" + filler + "\"}]}"));

    List<UexCommodityDto> commodities = client.getCommodities().data();

    assertTrue(commodities.isEmpty(), "an oversized body must not yield a partial parse");
    assertEquals(
        1.0,
        meterRegistry
            .get(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS)
            .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SOURCE_UEX)
            .counter()
            .count());
    assertEquals(1, server.getRequestCount(), "an oversized body is refused, not read again");
    assertEquals(0.0, retryCount());
  }

  @Test
  void getCommodities_happyPath_returnsParsedList() throws Exception {
    server.enqueue(
        new MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody(
                """
                {
                  "status": "ok",
                  "data": [
                    {"id": 1, "name": "Gold", "is_illegal": 0},
                    {"id": 2, "name": "Quantanium", "is_illegal": 1}
                  ]
                }
                """));

    List<UexCommodityDto> commodities = client.getCommodities().data();

    assertEquals(2, commodities.size());
    assertEquals("Gold", commodities.get(0).name());
    assertEquals("Quantanium", commodities.get(1).name());
    assertEquals(1, commodities.get(1).isIllegal());

    RecordedRequest req = server.takeRequest(1, TimeUnit.SECONDS);
    assertNotNull(req);
    assertEquals("/commodities", req.getPath());
    assertEquals("GET", req.getMethod());
  }

  @Test
  void getCommodities_serverError_returnsEmptyListInsteadOfThrowing() {
    server.enqueue(new MockResponse().setResponseCode(500).setBody("upstream exploded"));

    List<UexCommodityDto> commodities = client.getCommodities().data();

    assertNotNull(commodities, "fallback must return empty list, not null");
    assertTrue(commodities.isEmpty());
    assertEquals(
        1.0,
        meterRegistry
            .get(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS)
            .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SOURCE_UEX)
            .counter()
            .count(),
        "a swallowed UEX fetch error must increment"
            + " basetool_external_fetch_errors_total{source=uex}");
    assertEquals(1, server.getRequestCount(), "a 500 is not a failure in transit");
  }

  /**
   * A connection dropped on every request is repeated up to the attempt bound and then falls into
   * the counted fallback. The JDK client repeats a GET on a closed connection once by itself, so
   * the server sees at least one request per attempt.
   */
  @Test
  void getCommodities_connectionDroppedOnEveryAttempt_returnsEmptyList() {
    server.setDispatcher(
        new Dispatcher() {
          @Override
          public @NotNull MockResponse dispatch(@NotNull RecordedRequest request) {
            return new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST);
          }
        });

    UexClient.FetchResult<UexCommodityDto> result = client.getCommodities();

    assertTrue(result.data().isEmpty());
    assertFalse(result.complete(), "a read no attempt completed cannot vouch for its rows");
    assertEquals(properties.maxAttempts() - 1.0, retryCount());
    assertTrue(server.getRequestCount() >= properties.maxAttempts());
    assertEquals(1.0, fetchErrorCount(), "only the read that stayed failed counts as an error");
  }

  /**
   * A body cut off in transit, as a read timeout during the body leaves it, is read again; the
   * second answer applies as a complete fetch with no fetch error (REQ-DATA-052).
   */
  @Test
  void getRefineriesYields_bodyCutOffInTransit_isReadAgainAndTheSecondAnswerApplies() {
    String body = "{\"status\":\"ok\",\"data\":[{\"id\":7,\"id_commodity\":1,\"id_terminal\":42}]}";
    List<ILoggingEvent> events =
        captureLog(
            UexReadRetry.class,
            () -> {
              server.enqueue(
                  jsonOk(body).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY));
              server.enqueue(jsonOk(body));
            },
            () -> assertEquals(1, client.getRefineriesYields().size()));

    assertEquals(2, server.getRequestCount());
    assertEquals(0.0, fetchErrorCount(), "a read that recovered is no fetch error");
    assertEquals(1.0, retryCount());
    assertTrue(
        events.stream()
            .anyMatch(e ->
                e.getLevel() == Level.WARN
                    && e.getFormattedMessage()
                        .startsWith(
                            "UEX read of refineries yields failed in transit, attempt 2 of 3")),
        "each repetition must name the read and its attempt: " + messages(events));
  }

  /** A gateway status is read again, and a later healthy answer is a complete fetch. */
  @Test
  void getItemsForCategory_gatewayTimeoutThenHealthy_isComplete() {
    server.enqueue(new MockResponse().setResponseCode(504));
    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":[{\"id\":42,\"name\":\"Helmet\"}]}"));

    UexClient.FetchResult<UexItemDto> result = client.getItemsForCategory(3);

    assertTrue(result.complete(), "the repeated read got a usable answer");
    assertEquals(1, result.data().size());
    assertEquals(1.0, retryCount());
  }

  /** A body that does not decode is the upstream's answer, not a failure in transit. */
  @Test
  void getCommodities_bodyThatDoesNotDecode_isNotReadAgain() {
    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":[{\"id\":"));

    assertTrue(client.getCommodities().data().isEmpty());
    assertEquals(1, server.getRequestCount());
    assertEquals(1.0, fetchErrorCount());
  }

  /** One configured attempt reads once, even after a failure in transit. */
  @Test
  void oneConfiguredAttempt_readsOnce() {
    UexClient singleAttempt =
        clientFor(
            BoundProperties.bind(
                UexProperties.class,
                Map.of("api-url", server.url("/").toString(), "max-attempts", "1")));
    server.enqueue(new MockResponse().setResponseCode(503));

    assertTrue(singleAttempt.getCommodities().data().isEmpty());
    assertEquals(1, server.getRequestCount());
    assertEquals(0.0, retryCount());
  }

  @Test
  void getCommodities_emptyDataArray_returnsEmptyList() {
    server.enqueue(
        new MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody("{\"status\":\"ok\",\"data\":[]}"));

    List<UexCommodityDto> commodities = client.getCommodities().data();

    assertNotNull(commodities);
    assertTrue(commodities.isEmpty());
  }

  @Test
  void getCommodities_nullDataEnvelope_returnsEmptyListWithoutLoggingAnError() {
    Logger uexLog = (Logger) LoggerFactory.getLogger(UexClient.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    uexLog.addAppender(appender);
    try {
      server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":null}"));

      List<UexCommodityDto> commodities = client.getCommodities().data();

      assertNotNull(commodities, "null data must surface as an empty list, not null");
      assertTrue(commodities.isEmpty());
      assertTrue(
          appender.list.stream().noneMatch(e -> e.getLevel() == Level.ERROR),
          "null data is not a fetch failure — it must not be logged as ERROR");
    } finally {
      uexLog.detachAppender(appender);
    }
  }

  @Test
  void getCommoditiesPricesAll_happyPath_returnsParsedList() throws Exception {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","data":[
              {"id_commodity": 1, "price_buy": 12.5, "price_sell": 15.0}
            ]}
            """));

    List<UexCommodityPriceDto> prices = client.getCommoditiesPricesAll().data();

    assertEquals(1, prices.size());
    RecordedRequest req = server.takeRequest(1, TimeUnit.SECONDS);
    assertEquals("/commodities_prices_all", req.getPath());
  }

  /** An SCU quantity past the {@code int} range is read in full (REQ-DATA-030). */
  @Test
  void getCommoditiesPricesAll_scuValuePastTheIntRange_isReadInFull() {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","data":[
              {"id_commodity": 1, "id_terminal": 7, "scu_sell": 12, "scu_sell_avg": 4368560000}
            ]}
            """));

    UexClient.FetchResult<UexCommodityPriceDto> result = client.getCommoditiesPricesAll();

    assertTrue(result.complete());
    assertEquals(4_368_560_000L, result.data().getFirst().scuSellAvg());
    assertEquals(12L, result.data().getFirst().scuSell());
    assertNull(meterRegistry.find(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS).counter());
  }

  @Test
  void getCommodityPriceRanges_asksForTheTerminalsAndReadsTheMonthsRange() throws Exception {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","data":[
              {"id_commodity": 5, "id_terminal": 12, "commodity_name": "Aluminum",
               "price_buy_min_month": 0, "price_buy_max_month": 0,
               "price_sell_min_month": 3700, "price_sell_max_month": 3900.5,
               "price_sell_min_week": 3800, "game_version": "5.0.0", "date_modified": 1798377640}
            ]}
            """));

    UexClient.FetchResult<UexCommodityPriceRangeDto> result =
        client.getCommodityPriceRanges(List.of(12, 13));

    assertEquals(
        "/commodities_prices?id_terminal=12,13",
        server.takeRequest(1, TimeUnit.SECONDS).getPath().replace("//", "/"));
    assertTrue(result.complete());
    assertEquals(
        List.of(
            new UexCommodityPriceRangeDto(
                5,
                "Aluminum",
                12,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("3700"),
                new BigDecimal("3900.5"),
                "5.0.0",
                1_798_377_640L)),
        result.data());
  }

  @Test
  void getLiveGameVersion_readsTheVersionOfTheLiveServers() throws Exception {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","http_code":200,"data":{"live":"5.0.0","ptu":null},"message":""}
            """));

    assertEquals("5.0.0", client.getLiveGameVersion());

    assertEquals(
        "/game_versions", server.takeRequest(1, TimeUnit.SECONDS).getPath().replace("//", "/"));
    assertNull(meterRegistry.find(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS).counter());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"status\":\"ok\",\"data\":{\"live\":\" \"}}",
        "{\"status\":\"ok\",\"data\":null}",
        "{\"status\":\"error\",\"data\":{\"live\":\"5.0.0\"}}",
        "{\"status\":\"ok\",\"data\":[]}"
      })
  void getLiveGameVersion_withoutAUsableVersion_isACountedFailure(String body) {
    server.enqueue(jsonOk(body));
    SyncRunProgress.Snapshot run = progress.begin(UUID.randomUUID());

    assertNull(client.getLiveGameVersion());
    assertEquals(1.0, fetchErrorCount());
    assertEquals(SyncRunStatus.SUCCESS, run.status(), "the caller decides what a run lacks");
  }

  @Test
  void getCommoditiesPricesAll_unavailableOnEveryAttempt_returnsEmptyList() {
    for (int attempt = 0; attempt < properties.maxAttempts(); attempt++) {
      server.enqueue(new MockResponse().setResponseCode(503));
    }

    assertTrue(client.getCommoditiesPricesAll().data().isEmpty());
    assertEquals(properties.maxAttempts(), server.getRequestCount());
    assertEquals(properties.maxAttempts() - 1.0, retryCount());
    assertEquals(1.0, fetchErrorCount());
  }

  @Test
  void getStarSystems_happyPath_returnsParsedList() throws Exception {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","data":[
              {"id": 1, "name": "Stanton"},
              {"id": 2, "name": "Pyro"}
            ]}
            """));

    List<UexStarSystemDto> systems = client.getStarSystems().data();

    assertEquals(2, systems.size());
    RecordedRequest req = server.takeRequest(1, TimeUnit.SECONDS);
    assertEquals("/star_systems", req.getPath());
  }

  @Test
  void getStarSystems_clientError_returnsEmptyList() {
    server.enqueue(new MockResponse().setResponseCode(404));
    assertTrue(client.getStarSystems().data().isEmpty());
    assertEquals(1, server.getRequestCount(), "a 4xx is not a failure in transit");
  }

  @Test
  void getCompanies_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getCompanies, "/companies");
  }

  @Test
  void getVehicles_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getVehicles, "/vehicles");
  }

  @Test
  void getCities_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getCities, "/cities");
  }

  @Test
  void getFactions_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getFactions, "/factions");
  }

  @Test
  void getJurisdictions_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getJurisdictions, "/jurisdictions");
  }

  @Test
  void getMoons_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getMoons, "/moons");
  }

  @Test
  void getOrbits_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getOrbits, "/orbits");
  }

  @Test
  void getOutposts_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getOutposts, "/outposts");
  }

  @Test
  void getPlanets_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getPlanets, "/planets");
  }

  @Test
  void getPoi_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getPoi, "/poi");
  }

  @Test
  void getSpaceStations_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getSpaceStations, "/space_stations");
  }

  @Test
  void getTerminals_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getTerminals, "/terminals");
  }

  @Test
  void getRefineriesMethods_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getRefineriesMethods, "/refineries_methods");
  }

  @Test
  void getJumpPoints_bindsTheGatewayOrbitsOfOneDirection() throws Exception {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","data":[
              {"id": 1, "id_star_system_origin": 68, "id_star_system_destination": 64,
               "id_orbit_origin": 360, "id_orbit_destination": 398}
            ]}
            """));

    UexClient.FetchResult<UexJumpPointDto> result = client.getJumpPoints();

    assertEquals(
        "/jump_points", server.takeRequest(1, TimeUnit.SECONDS).getPath().replace("//", "/"));
    assertTrue(result.complete());
    assertEquals(List.of(new UexJumpPointDto(1, 68, 64, 360, 398)), result.data());
  }

  @Test
  void getOrbitDistances_asksForOnePairAndReadsTheDistanceString() throws Exception {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","data":[
              {"id": 7, "id_star_system_origin": 68, "id_star_system_destination": 64,
               "id_orbit_origin": 360, "id_orbit_destination": 398, "distance": "77"}
            ]}
            """));

    UexClient.FetchResult<UexOrbitDistanceDto> result = client.getOrbitDistances(68, 64);

    assertEquals(
        "/orbits_distances?id_star_system_origin=68&id_star_system_destination=64",
        server.takeRequest(1, TimeUnit.SECONDS).getPath().replace("//", "/"));
    assertTrue(result.complete());
    assertEquals(List.of(new UexOrbitDistanceDto(7, 360, 398, 77)), result.data());
  }

  @Test
  void getRefineriesYields_hitsCorrectEndpoint() throws Exception {
    assertHitsEndpoint(client::getRefineriesYields, "/refineries_yields");
  }

  @Test
  void getRefineriesYields_bindsTheWeekAndMonthAverages() {
    server.enqueue(
        jsonOk(
            """
            {"status":"ok","data":[
              {"id": 7, "id_commodity": 1, "id_terminal": 42,
               "value": 5, "value_week": 4, "value_month": -2},
              {"id": 8, "id_commodity": 2, "id_terminal": 42, "value": 3}
            ]}
            """));

    List<UexRefineryYieldDto> yields = client.getRefineriesYields();

    assertEquals(new UexRefineryYieldDto(7, 1, 42, 5, 4, -2), yields.get(0));
    assertEquals(new UexRefineryYieldDto(8, 2, 42, 3, null, null), yields.get(1));
  }

  @Test
  void repeatedCalls_sendNoConditionalHeader_evenWhenTheResponseCarriesAnEtag() throws Exception {
    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":[]}").setHeader("ETag", "\"abc-123\""));
    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":[]}"));

    client.getCommodities();
    client.getCommodities();

    server.takeRequest(1, TimeUnit.SECONDS);
    RecordedRequest secondReq = server.takeRequest(1, TimeUnit.SECONDS);
    assertNotNull(secondReq);
    assertNull(
        secondReq.getHeader("If-None-Match"),
        "UEX serves no ETag, so the client never sends a conditional request");
  }

  @Test
  void getVehicles_keepsAFractionalCargoCapacity() {
    server.enqueue(
        jsonOk("{\"status\":\"ok\",\"data\":[{\"id\":1,\"name\":\"ATLS GEO\",\"scu\":0.8}]}"));

    List<UexVehicleDto> rows = client.getVehicles().data();

    assertEquals(new BigDecimal("0.8"), rows.get(0).scu(), "0.8 SCU must not truncate to 0");
  }

  @Test
  void getItemsForCategory_freshResponse_returnsCompleteData() throws Exception {
    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":[{\"id\":42,\"name\":\"Helmet\"}]}"));

    UexClient.FetchResult<UexItemDto> result = client.getItemsForCategory(3);

    assertTrue(result.complete(), "a healthy 200 is a complete answer");
    assertEquals(1, result.data().size());
    assertEquals(42, result.data().get(0).id());

    RecordedRequest req = server.takeRequest(1, TimeUnit.SECONDS);
    assertNotNull(req);
    assertEquals("/items?id_category=3", req.getPath());
  }

  @Test
  void getItemsForCategory_empty200_returnsEmptyCompleteData() {
    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":[]}"));

    UexClient.FetchResult<UexItemDto> result = client.getItemsForCategory(7);

    assertTrue(result.complete(), "an empty 200 is a usable answer");
    assertTrue(result.data().isEmpty());
  }

  @Test
  void healthy200_logsCompletionInfoWithRowCountAndEnvelopeStatus() {
    String body = "{\"status\":\"ok\",\"data\":[{\"id\":1,\"name\":\"Gold\"}]}";
    List<ILoggingEvent> events =
        captureUexLog(() -> server.enqueue(jsonOk(body)), client::getCommodities);

    ILoggingEvent completion =
        events.stream()
            .filter(e -> e.getFormattedMessage().startsWith("Fetched 1 commodities"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no completion line: " + messages(events)));
    assertEquals(Level.INFO, completion.getLevel(), "a healthy fetch completes at INFO");
    assertTrue(
        completion.getFormattedMessage().contains("'ok'"),
        "the completion line must report the envelope status it read: "
            + completion.getFormattedMessage());
  }

  @Test
  void nullDataUnderOkStatus_isAnEmptyResultSetAndDoesNotCount() {
    List<ILoggingEvent> events =
        captureUexLog(
            () -> server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":null,\"message\":\"\"}")),
            client::getCommodities);

    assertTrue(
        events.stream().noneMatch(e -> e.getLevel() == Level.WARN),
        "an empty result set is healthy and must not WARN: " + messages(events));
    assertEquals(
        0.0,
        fetchErrorCount(),
        "an empty result set must NOT increment"
            + " basetool_external_fetch_errors_total{source=uex}");

    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":null,\"message\":\"\"}"));
    UexClient.FetchResult<UexCommodityDto> result = client.getCommodities();
    assertTrue(result.data().isEmpty(), "absent data still reads as zero rows");
    assertTrue(result.complete(), "an empty result set is a usable answer");
  }

  @Test
  void nullDataUnderNonOkStatus_stillWarnsAndCounts() {
    List<ILoggingEvent> events =
        captureUexLog(
            () -> server.enqueue(jsonOk("{\"status\":\"error\",\"data\":null}")),
            client::getCommodities);

    assertTrue(
        events.stream()
            .anyMatch(e ->
                e.getLevel() == Level.WARN
                    && e.getFormattedMessage().contains("envelope status 'error'")),
        "a self-declared upstream failure must WARN even with no data: " + messages(events));
    assertEquals(
        1.0, fetchErrorCount(), "a non-ok envelope status counts regardless of the data field");
  }

  @Test
  void nonOkEnvelopeStatus_warnsAndCounts_butStillReturnsTheRows() {
    String body = "{\"status\":\"error\",\"data\":[{\"id\":1,\"name\":\"Gold\"}]}";
    List<ILoggingEvent> events =
        captureUexLog(() -> server.enqueue(jsonOk(body)), client::getCommodities);

    assertTrue(
        events.stream()
            .anyMatch(e ->
                e.getLevel() == Level.WARN
                    && e.getFormattedMessage().contains("envelope status 'error'")),
        "a self-declared upstream failure must WARN: " + messages(events));
    assertEquals(1.0, fetchErrorCount(), "a non-ok envelope status must count as a fetch error");

    server.enqueue(jsonOk(body));
    assertEquals(
        1,
        client.getCommodities().data().size(),
        "the client stays fail-soft: the rows are still handed to the caller");
  }

  @Test
  void blankEnvelopeStatus_isNotTreatedAsAnAnomaly() {
    List<ILoggingEvent> events =
        captureUexLog(
            () -> server.enqueue(jsonOk("{\"data\":[{\"id\":1,\"name\":\"Gold\"}]}")),
            client::getCommodities);

    assertTrue(
        events.stream().noneMatch(e -> e.getLevel() == Level.WARN),
        "an absent status must not warn: " + messages(events));
    assertEquals(0.0, fetchErrorCount(), "an absent status is not a fetch error");
  }

  /**
   * Runs {@code arrange} then {@code call} with a {@link ListAppender} attached to the {@link
   * UexClient} logger and returns everything it logged.
   *
   * @param arrange enqueues the responses (and any priming calls) the scenario needs
   * @param call the client call under test
   * @return the log events the client emitted during {@code arrange} and {@code call}
   */
  private List<ILoggingEvent> captureUexLog(Runnable arrange, Runnable call) {
    return captureLog(UexClient.class, arrange, call);
  }

  /**
   * Runs {@code arrange} then {@code call} with a {@link ListAppender} attached to the logger of
   * {@code type} and returns everything it logged.
   *
   * @param type the class whose logger is captured
   * @param arrange enqueues the responses the scenario needs
   * @param call the client call under test
   * @return the log events of that logger during {@code arrange} and {@code call}
   */
  private static List<ILoggingEvent> captureLog(Class<?> type, Runnable arrange, Runnable call) {
    Logger logger = (Logger) LoggerFactory.getLogger(type);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      arrange.run();
      call.run();
      return List.copyOf(appender.list);
    } finally {
      logger.detachAppender(appender);
    }
  }

  /**
   * Reads the current {@code basetool_external_fetch_retries_total{source=uex}} value.
   *
   * @return the counter value, or {@code 0} when nothing was repeated
   */
  private double retryCount() {
    return meterRegistry
        .find(CatalogueMetricNames.EXTERNAL_FETCH_RETRIES)
        .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SOURCE_UEX)
        .counters()
        .stream()
        .mapToDouble(io.micrometer.core.instrument.Counter::count)
        .sum();
  }

  /**
   * Reads the current {@code basetool_external_fetch_errors_total{source=uex}} value, tolerating an
   * unregistered counter (nothing failed yet) as {@code 0}.
   *
   * @return the counter value, or {@code 0} when the counter was never touched
   */
  private double fetchErrorCount() {
    return meterRegistry
        .find(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS)
        .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SOURCE_UEX)
        .counters()
        .stream()
        .mapToDouble(io.micrometer.core.instrument.Counter::count)
        .sum();
  }

  /**
   * Renders captured log events for an assertion failure message.
   *
   * @param events the captured events
   * @return one {@code LEVEL message} line per event
   */
  private static String messages(List<ILoggingEvent> events) {
    return events.stream()
        .map(e -> e.getLevel() + " " + e.getFormattedMessage())
        .reduce("", (a, b) -> a + "\n" + b);
  }

  private MockResponse jsonOk(String body) {
    return new MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body);
  }

  private void assertHitsEndpoint(Runnable call, String expectedPath) throws InterruptedException {
    server.enqueue(jsonOk("{\"status\":\"ok\",\"data\":[]}"));
    call.run();
    RecordedRequest req = server.takeRequest(1, TimeUnit.SECONDS);
    assertNotNull(req, "client did not issue an HTTP request");
    assertEquals(expectedPath, req.getPath());
    assertEquals("GET", req.getMethod());
  }
}
