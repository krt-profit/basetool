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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.sharing.client.ShareCodeBackendClient;
import de.greluc.krt.profit.basetool.frontend.sharing.model.ShareLookupRequest;
import de.greluc.krt.profit.basetool.frontend.sharing.web.ShareCodeProxyController;
import de.greluc.krt.profit.basetool.frontend.support.RealBackendApiClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.FlightBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.MissionRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.RouteJobBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.StopRatingBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.StoredRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.UnitRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightEnded;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightMarksRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightStartRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightStepRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightTickRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.FlightWriteRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteContentRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteOrderRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRoutePlanRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MissionRouteSearchRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RatingObject;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.RouteBase;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteDetail;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabel;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteOpenRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.SharedRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopRatingRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.StopRatingResetResult;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteDetail;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteSummary;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * The proxies of the route pages against a backend stand-in (REQ-TRADE-039, REQ-TRADE-089,
 * REQ-TRADE-133).
 */
class RouteProxyControllerTest {

  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final String CODE = "R7KQ2M9XPD";

  private MockWebServer server;
  private RouteJobProxyController jobs;
  private StoredRouteProxyController stored;
  private ShareCodeProxyController codes;
  private StopRatingProxyController ratings;
  private UnitRouteProxyController units;
  private MissionRouteProxyController missions;
  private OperationRouteProxyController operations;
  private FlightProxyController flights;

  @BeforeEach
  void setUp() throws Exception {
    server = new MockWebServer();
    server.start();
    BackendApiClient backend =
        RealBackendApiClient.over(WebClient.builder().baseUrl(server.url("/").toString()).build());
    jobs = new RouteJobProxyController(new RouteJobBackendClient(backend));
    stored = new StoredRouteProxyController(new StoredRouteBackendClient(backend));
    codes = new ShareCodeProxyController(new ShareCodeBackendClient(backend));
    ratings = new StopRatingProxyController(new StopRatingBackendClient(backend));
    units = new UnitRouteProxyController(new UnitRouteBackendClient(backend));
    missions = new MissionRouteProxyController(new MissionRouteBackendClient(backend));
    operations = new OperationRouteProxyController(new MissionRouteBackendClient(backend));
    flights = new FlightProxyController(new FlightBackendClient(backend));
  }

  @AfterEach
  void tearDown() throws Exception {
    server.shutdown();
  }

  @ParameterizedTest
  @ValueSource(strings = {"-0.5", "4.5", "25.9"})
  void aFractionalSafetyMarginNeverReachesTheBackend(String margin) throws Exception {
    askWithLimits(margin, "3").andExpect(status().isBadRequest());

    assertThat(server.getRequestCount()).isZero();
  }

  @Test
  void aFractionalCommodityLimitNeverReachesTheBackend() throws Exception {
    askWithLimits("5", "1.5").andExpect(status().isBadRequest());

    assertThat(server.getRequestCount()).isZero();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 3, Integer.MAX_VALUE})
  void wholeSafetyMarginAndCommodityLimitReachTheBackendIntact(int limit) throws Exception {
    askWithLimits("5.0", Integer.toString(limit)).andExpect(status().isAccepted());

    RecordedRequest sent = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(sent).isNotNull();
    var request = JsonMapper.builder().build().readTree(sent.getBody().readUtf8());
    assertThat(request.path("safetyMarginPercent").toString()).isEqualTo("5");
    assertThat(request.path("commodities").path("maxDistinctCommodities").toString())
        .isEqualTo(Integer.toString(limit));
  }

  private ResultActions askWithLimits(String margin, String limit) throws Exception {
    server.enqueue(
        json(202, "{\"deadlineSeconds\":60,\"vanished\":0,\"ahead\":0,\"improvements\":0}"));
    String body =
        """
        {"ships":[{"shipTypeId":"%s","reservedScu":0}],"roundTrip":false,"safetyMarginPercent":%s,
         "commodities":{"maxDistinctCommodities":%s}}
        """
            .formatted(ID, margin, limit);
    return MockMvcBuilders.standaloneSetup(jobs)
        .build()
        .perform(
            post("/api/proxy/trade-routes/jobs/search")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
  }

  @Test
  void aReadIsNeverKeptByTheBrowser() throws Exception {
    server.enqueue(json(200, "{\"id\":\"" + ID + "\",\"status\":\"RUNNING\"}"));

    ResponseEntity<Object> answer = jobs.job(ID);

    assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(answer.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/jobs/" + ID);
  }

  @Test
  void aShipIsNeverCachedAndLossOfAccessReachesThePicker() {
    server.enqueue(json(200, "{\"id\":\"" + ID + "\",\"loadouts\":[]}"));
    server.enqueue(problem(404, "NOT_FOUND"));
    assertThat(jobs.ship(ID).getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(jobs.ship(ID).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void aStoredRouteIsReadWithoutOpeningIt() throws Exception {
    server.enqueue(json(200, "{\"plan\":{\"title\":\"A to B\"}}"));
    server.enqueue(json(200, "{\"plan\":{\"title\":\"B to C\"}}"));
    server.enqueue(problem(404, "NOT_FOUND"));

    ResponseEntity<Object> saved = stored.read(ID);
    ResponseEntity<Object> unit = units.read(OTHER);

    assertThat(saved.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(saved.getBody())
        .isInstanceOfSatisfying(
            SavedRouteDetail.class, route -> assertThat(route.plan().title()).isEqualTo("A to B"));
    assertThat(unit.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(unit.getBody())
        .isInstanceOfSatisfying(
            UnitRouteDetail.class, route -> assertThat(route.plan().title()).isEqualTo("B to C"));
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/saved/" + ID);
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/unit/" + OTHER);
    assertThat(stored.read(ID).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void aStoppedJobAnswersItsState() throws Exception {
    server.enqueue(json(200, "{\"id\":\"" + ID + "\",\"status\":\"STOPPED\"}"));

    assertThat(jobs.stop(ID).getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(asked()).isEqualTo("POST /api/v1/trade-routes/jobs/" + ID + "/stop");
  }

  @Test
  void aFullSlotKeepsItsCodeAndItsRetryAfter() {
    server.enqueue(
        problem(503, "TRADE_ROUTE_LONG_SLOT_FULL").setHeader(HttpHeaders.RETRY_AFTER, "17"));

    ResponseEntity<Object> answer = stored.open(ID);

    assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(answer.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("17");
    assertThat(String.valueOf(answer.getBody())).contains("TRADE_ROUTE_LONG_SLOT_FULL");
  }

  @Test
  void aDeletedRouteNamesTheVersionThePageSaw() throws Exception {
    server.enqueue(new MockResponse().setResponseCode(204));

    assertThat(stored.delete(ID, 7L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(asked()).isEqualTo("DELETE /api/v1/trade-routes/saved/" + ID + "?contentVersion=7");
  }

  @Test
  void aConflictReachesThePageAsAConflict() {
    server.enqueue(problem(409, "OPTIMISTIC_LOCK"));

    assertThat(stored.delete(ID, 7L).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void aCodeTravelsInTheBodyAndNeverInTheAddress() throws Exception {
    for (Supplier<ResponseEntity<Object>> call :
        List.<Supplier<ResponseEntity<Object>>>of(
            () -> stored.openShared(new SharedRouteOpenRequest(CODE)),
            () -> codes.lookUp(new ShareLookupRequest(CODE)))) {
      server.enqueue(problem(404, "NOT_FOUND"));

      assertThat(call.get().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

      RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
      assertThat(request).isNotNull();
      assertThat(request.getPath()).doesNotContain(CODE);
      assertThat(request.getBody().readUtf8()).contains(CODE);
    }
  }

  @Test
  void theRatingsOfARouteNameItsTerminals() throws Exception {
    server.enqueue(json(200, "{\"dataVersion\":\"v1\"}"));
    server.enqueue(json(200, "{\"dataVersion\":\"v1\"}"));

    assertThat(ratings.ratings(Set.of()).getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/ratings");

    ratings.ratings(Set.of(ID, OTHER));
    assertThat(asked())
        .isEqualTo("GET /api/v1/trade-routes/ratings?terminalId=" + ID + "%2C" + OTHER);
  }

  @Test
  void aReportReachesTheBackendAsItWasMade() throws Exception {
    server.enqueue(new MockResponse().setResponseCode(204));

    ResponseEntity<Object> answer =
        ratings.report(new StopRatingRequest(new RatingObject("BUGS", null, ID, null, null), 4));

    assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(request).isNotNull();
    assertThat(request.getPath()).isEqualTo("/api/v1/trade-routes/ratings");
    assertThat(request.getBody().readUtf8())
        .contains("\"scale\":\"BUGS\"", "\"terminalId\":\"" + ID, "\"value\":4");
  }

  @Test
  void theOwnReportsAreListedAndDeletedOneByOne() throws Exception {
    server.enqueue(json(200, "[]"));
    server.enqueue(new MockResponse().setResponseCode(204));
    server.enqueue(problem(404, "NOT_FOUND"));

    assertThat(ratings.own().getBody()).isEqualTo(List.of());
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/ratings/mine");
    assertThat(ratings.delete(ID).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(asked()).isEqualTo("DELETE /api/v1/trade-routes/ratings/mine/" + ID);
    assertThat(ratings.delete(ID).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void aResetSaysHowManyReportsItRemoved_asFarAsThatMayBeTold() throws Exception {
    server.enqueue(json(200, "{\"removed\":3}"));
    server.enqueue(json(200, "{\"removed\":null}"));
    RatingObject place = new RatingObject("DANGER", ID, null, null, null);

    assertThat(ratings.reset(place).getBody()).isEqualTo(new StopRatingResetResult(3));
    assertThat(asked()).isEqualTo("POST /api/v1/trade-routes/ratings/reset");
    assertThat(ratings.reset(place).getBody()).isEqualTo(new StopRatingResetResult(null));
  }

  @Test
  void theSharesAreReadWithTheirCodes() throws Exception {
    server.enqueue(json(200, "[{\"id\":\"" + ID + "\",\"code\":\"" + CODE + "\"}]"));

    ResponseEntity<Object> shares = stored.shared();

    assertThat(shares.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(shares.getBody())
        .asInstanceOf(list(SharedRouteSummary.class))
        .singleElement()
        .satisfies(share -> assertThat(share.code()).isEqualTo(CODE));
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/shared");
  }

  @Test
  void aRouteReachesItsUnitAsACopyOfTheJobsResult() throws Exception {
    server.enqueue(json(201, "{\"id\":\"" + ID + "\"}"));

    ResponseEntity<Object> answer =
        units.add(new UnitRouteCreateRequest(OTHER, new RouteBase(ID, 0), null, "Gold", null));

    assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(request).isNotNull();
    assertThat(request.getPath()).isEqualTo("/api/v1/trade-routes/unit");
    assertThat(request.getBody().readUtf8())
        .contains("\"owningOrgUnitId\":\"" + OTHER, "\"jobId\":\"" + ID);
  }

  @Test
  void theUnitRoutesAreReadForTheActiveContextOrForOneUnit() throws Exception {
    server.enqueue(json(200, "[{\"id\":\"" + ID + "\",\"name\":\"Gold\",\"own\":true}]"));
    server.enqueue(json(200, "[]"));

    ResponseEntity<Object> all = units.list(null);

    assertThat(all.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(all.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(all.getBody())
        .asInstanceOf(list(UnitRouteSummary.class))
        .singleElement()
        .satisfies(route -> assertThat(route.id()).isEqualTo(ID))
        .satisfies(route -> assertThat(route.own()).isTrue());
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/unit");
    units.list(OTHER);
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/unit?orgUnitId=" + OTHER);
  }

  @Test
  void theRoutesOfAnotherUnitAreRefusedAsTheBackendRefusesThem() {
    server.enqueue(json(403, "{\"status\":403}"));

    assertThat(units.list(OTHER).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void aUnitRouteIsRenamedUpdatedOpenedAndDeletedAtItsOwnAddress() throws Exception {
    String route = "/api/v1/trade-routes/unit/" + ID;
    server.enqueue(json(200, "[]"));
    server.enqueue(json(200, "{}"));
    server.enqueue(json(200, "{}"));
    server.enqueue(json(202, "{}"));
    server.enqueue(new MockResponse().setResponseCode(204));

    assertThat(units.targets().getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET /api/v1/trade-routes/unit/targets");
    units.relabel(ID, new SavedRouteLabelRequest("Gold", null, 1L));
    assertThat(asked()).isEqualTo("PUT " + route + "/label");
    units.replaceContent(ID, new SavedRouteContentRequest(new RouteBase(OTHER, 0), 1L));
    assertThat(asked()).isEqualTo("PUT " + route + "/content");
    assertThat(units.open(ID).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    assertThat(asked()).isEqualTo("POST " + route + "/open");
    assertThat(units.delete(ID, 7L).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(asked()).isEqualTo("DELETE " + route + "?contentVersion=7");
  }

  @Test
  void aMissionsRoutesAreReadOrderedAndChangedBelowTheirMission() throws Exception {
    String list = "/api/v1/missions/" + OTHER + "/trade-routes";
    String route = list + "/" + ID;
    IntStream.range(0, 7).forEach(_ -> server.enqueue(json(200, "{}")));

    assertThat(missions.list(OTHER).getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET " + list);
    assertThat(missions.read(OTHER, ID).getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET " + route);
    MissionRouteCreateRequest added =
        new MissionRouteCreateRequest(1L, null, ID, null, null, null, "Gold", null);
    assertThat(missions.add(OTHER, added).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(asked()).isEqualTo("POST " + list);
    missions.reorder(OTHER, new MissionRouteOrderRequest(1L, List.of(ID)));
    assertThat(asked()).isEqualTo("PUT " + list + "/order");
    missions.relabel(OTHER, ID, new SavedRouteLabelRequest("Gold", null, 1L));
    assertThat(asked()).isEqualTo("PUT " + route + "/label");
    missions.replaceContent(
        OTHER, ID, new MissionRouteContentRequest(new RouteBase(ID, 0), 1L, List.of()));
    assertThat(asked()).isEqualTo("PUT " + route + "/content");
    missions.remove(OTHER, ID, 7L);
    assertThat(asked()).isEqualTo("DELETE " + route + "?routesVersion=7");
  }

  @Test
  void anOperationsRoutesAreReadBelowTheOperation() throws Exception {
    server.enqueue(json(200, "[]"));

    ResponseEntity<Object> answer = operations.list(OTHER);

    assertThat(answer.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET /api/v1/operations/" + OTHER + "/trade-routes");
  }

  @Test
  void aMissionsJobsStartBelowTheirMission() throws Exception {
    String list = "/api/v1/missions/" + OTHER + "/trade-routes";
    IntStream.range(0, 4).forEach(_ -> server.enqueue(json(202, "{}")));

    assertThat(missions.open(OTHER, ID).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    assertThat(asked()).isEqualTo("POST " + list + "/" + ID + "/open");
    assertThat(missions.copy(OTHER, ID).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    assertThat(asked()).isEqualTo("POST " + list + "/" + ID + "/copy");
    missions.plan(OTHER, ID, new MissionRoutePlanRequest(List.of(), null));
    assertThat(asked()).isEqualTo("POST " + list + "/" + ID + "/plan");
    missions.search(OTHER, new MissionRouteSearchRequest(List.of(), null, Set.of()));
    assertThat(asked()).isEqualTo("POST " + list + "/search");
  }

  @Test
  void theFlightIsReadAndWrittenAtItsOwnAddress() throws Exception {
    String flight = "/api/v1/trade-routes/flight";
    String own = flight + "/" + ID;
    FlightWriteRequest seen = new FlightWriteRequest(3L);
    server.enqueue(json(200, "{\"id\":\"" + ID + "\"}"));
    server.enqueue(json(201, "{}"));
    IntStream.range(0, 5).forEach(_ -> server.enqueue(json(200, "{}")));

    assertThat(flights.current().getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET " + flight);
    assertThat(
            flights
                .start(new FlightStartRequest(ID, OTHER, 0, "UNIT", null, OTHER, ID), null)
                .getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    assertThat(asked()).isEqualTo("POST " + flight);
    flights.move(ID, new FlightStepRequest(0, 1, 0), null);
    assertThat(asked()).isEqualTo("POST " + own + "/position");
    flights.mark(ID, new FlightMarksRequest(List.of(), 3L), null);
    assertThat(asked()).isEqualTo("PUT " + own + "/marks");
    flights.undo(ID, seen, null);
    assertThat(asked()).isEqualTo("POST " + own + "/undo");
    flights.redo(ID, seen, null);
    assertThat(asked()).isEqualTo("POST " + own + "/redo");
    flights.takeShips(ID, seen, null);
    assertThat(asked()).isEqualTo("POST " + own + "/ships");
  }

  @Test
  void aStartAndAStepTellTheBackendWhichOneTheyAre() throws Exception {
    server.enqueue(json(201, "{}"));
    server.enqueue(json(200, "{}"));

    flights.start(new FlightStartRequest(ID, OTHER, 0, "COMPUTED", null, null, null), null);
    flights.move(ID, new FlightStepRequest(0, 1, 7), null);

    assertThat(sentBody()).contains("\"startId\":\"" + ID + "\"");
    assertThat(sentBody()).contains("\"stepCounter\":7");
  }

  private String sentBody() throws InterruptedException {
    RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(request).isNotNull();
    return request.getBody().readUtf8();
  }

  @Test
  void aTickReachesTheBackendWithItsQuantityItsPriceAndItsVersion() throws Exception {
    server.enqueue(json(200, "{}"));

    flights.tick(ID, OTHER, new FlightTickRequest(true, 96, new BigDecimal("12.5"), 4L), null);

    RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(request).isNotNull();
    assertThat(request.getPath())
        .isEqualTo("/api/v1/trade-routes/flight/" + ID + "/loading-jobs/" + OTHER);
    assertThat(request.getBody().readUtf8())
        .contains("\"ticked\":true", "\"scu\":96", "\"price\":12.5", "\"version\":4");
  }

  @Test
  void anEndedFlightNamesItsEntryInTheHistory() throws Exception {
    FlightWriteRequest seen = new FlightWriteRequest(3L);
    server.enqueue(json(200, "{\"historyEntryId\":\"" + OTHER + "\"}"));
    server.enqueue(json(200, "{\"historyEntryId\":\"" + OTHER + "\"}"));

    assertThat(flights.finish(ID, seen, null).getBody()).isEqualTo(new FlightEnded(OTHER));
    assertThat(asked()).isEqualTo("POST /api/v1/trade-routes/flight/" + ID + "/finish");
    assertThat(flights.abandon(ID, seen, null).getBody()).isEqualTo(new FlightEnded(OTHER));
    assertThat(asked()).isEqualTo("POST /api/v1/trade-routes/flight/" + ID + "/abandon");
  }

  @Test
  void aMemberWithoutAFlightLeavesNoContent() {
    server.enqueue(new MockResponse().setResponseCode(204));

    ResponseEntity<Object> none = flights.current();

    assertThat(none.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(none.getHeaders().getCacheControl()).isEqualTo("no-store");
  }

  @Test
  void aFlightNobodyCouldReadIsNoMissingFlight() {
    server.enqueue(problem(404, "TRADE_ROUTES_DISABLED"));

    ResponseEntity<Object> answer = flights.current();

    assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(String.valueOf(answer.getBody())).contains("TRADE_ROUTES_DISABLED");
  }

  @Test
  void theEndedFlightsAreReadDeletedPlannedAnewAndSaved() throws Exception {
    String list = "/api/v1/trade-routes/flight-history";
    server.enqueue(json(200, "[]"));
    server.enqueue(json(200, "{}"));
    server.enqueue(new MockResponse().setResponseCode(204));
    server.enqueue(json(202, "{}"));
    server.enqueue(json(201, "{}"));

    assertThat(flights.ended().getBody()).isEqualTo(List.of());
    assertThat(asked()).isEqualTo("GET " + list);
    assertThat(flights.ended(ID).getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(asked()).isEqualTo("GET " + list + "/" + ID);
    assertThat(flights.delete(ID).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(asked()).isEqualTo("DELETE " + list + "/" + ID);
    assertThat(flights.replan(ID).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    assertThat(asked()).isEqualTo("POST " + list + "/" + ID + "/replan");
    assertThat(flights.save(ID, new SavedRouteLabel("Gold", null)).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    assertThat(asked()).isEqualTo("POST " + list + "/" + ID + "/save");
  }

  private String asked() throws InterruptedException {
    RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
    assertThat(request).isNotNull();
    return request.getMethod() + " " + request.getPath();
  }

  private static MockResponse json(int status, String body) {
    return new MockResponse()
        .setResponseCode(status)
        .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .setBody(body);
  }

  private static MockResponse problem(int status, String code) {
    return json(status, "{\"status\":" + status + ",\"code\":\"" + code + "\"}")
        .setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE);
  }
}
