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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.HANGAR;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.PATH;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.PLAN;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertAnswers;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertRefused;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarRequest;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarShips;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CautiousEarnings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/** Route jobs of an exchange client in the running application (REQ-TXCH-009 to -013). */
@SpringBootTest
class ExchangeTradeRouteJobsTest {

  private static final String JOB_SCHEMA = "trade-route-job.schema.json";
  private static final String JOBS = "/jobs/";
  private static final String SEARCH = JOBS + "search";
  private static final String WITH_HANGAR = PLAN + "," + HANGAR;

  @Autowired private WebApplicationContext context;
  @Autowired private RouteJobs jobs;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;
  private UUID hauler;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
    hauler = world.shipType(96);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void aSearchOfOnlyAShipListUsesTheExchangeDefaults() throws Exception {
    MockHttpServletResponse started = search("{\"ships\":[%s]}".formatted(ship()));
    JsonNode job = assertAnswers(started, 202);
    ExchangePublishedSchemas.assertMatches(JOB_SCHEMA, started.getContentAsString(), "the start");

    JsonNode ended = ended(job.path("id").asString());

    assertThat(ended.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(ended.path("request").has("maxStops")).isFalse();
    assertThat(ended.at("/request/roundTrip").asBoolean()).isFalse();
    assertThat(ended.path("request").has("objective")).isFalse();
    assertThat(ended.at("/request/places/locationKinds").size()).isEqualTo(4);
    assertThat(ended.at("/request/safetyMarginPercent").asInt(-1)).isEqualTo(5);
    assertThat(storedRequest(job).commodities().maxDistinctCommodities()).isZero();
    assertThat(ended.at("/request/commodities").has("maxDistinctCommodities")).isFalse();
    assertThat(ended.at("/ships/0/shipTypeBt").asString()).isEqualTo(hauler.toString());
    assertThat(ended.path("defaultLoadouts").asBoolean()).isTrue();
    assertThat(ended.path("ahead").asInt(-1)).isZero();
    assertThat(ended.path("improvements").asInt(-1)).isNotNegative();
    assertThat(ended.at("/result/dataVersion").asString()).isNotBlank();
  }

  @Test
  void explicitExchangeFiltersKeepUnlimitedCommodities() throws Exception {
    JsonNode job =
        assertAnswers(
            search("{\"ships\":[%s],\"commodities\":{\"illegalAllowed\":true}}".formatted(ship())),
            202);

    assertThat(storedRequest(job).commodities().maxDistinctCommodities()).isZero();
    assertThat(job.at("/request/commodities/illegalAllowed").asBoolean()).isTrue();
    assertThat(job.at("/request/commodities").has("maxDistinctCommodities")).isFalse();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 12, 25})
  void aSearchPlansWithTheSafetyMarginItAsksFor(int margin) throws Exception {
    JsonNode job =
        assertAnswers(
            search("{\"ships\":[%s],\"safetyMarginPercent\":%d}".formatted(ship(), margin)), 202);

    assertThat(job.at("/request/safetyMarginPercent").asInt(-1)).isEqualTo(margin);
  }

  @Test
  void aJobBelongsToItsMemberAndClient() throws Exception {
    String id = started(jobs, new RandomRoutes().route()).jobId().toString();

    assertAnswers(world.read(JOBS + id, PLAN), 200);

    String other = world.client("tr-other-" + UUID.randomUUID().toString().substring(0, 8));
    assertExpired(world.perform(get(PATH + JOBS + id), world.member(), other, PLAN));
    assertExpired(
        world.perform(get(PATH + JOBS + id), world.member(Roles.KRT_MEMBER), world.client(), PLAN));
    assertExpired(world.read(JOBS + UUID.randomUUID(), PLAN));
    RouteBase web =
        JobsForSaving.ended(
            jobs, new JobOwner(world.member(), RouteJobChannel.WEB), new RandomRoutes().route());
    assertExpired(world.read(JOBS + web.jobId(), PLAN));
  }

  @Test
  void aJobWithAHangarShipIsShownOnlyWithTheHangarScope() throws Exception {
    RouteRequest request = hangarRequest();
    RouteBase base =
        JobsForSaving.ended(
            jobs,
            new JobOwner(world.member(), new RouteJobChannel(world.client())),
            new RandomRoutes().route(),
            request,
            hangarShips(request));
    String job = JOBS + base.jobId();

    assertRefused(world.read(job, PLAN), 403, "SCOPE_MISSING");
    assertRefused(world.send(job + "/stop", "", PLAN), 403, "SCOPE_MISSING");
    assertThat(
            assertAnswers(world.read(job, WITH_HANGAR), 200)
                .at("/request/ships/0/hangarShip")
                .asString())
        .isEqualTo(String.valueOf(request.ships().getFirst().hangarShipId()));
    assertAnswers(world.send(job + "/stop", "", WITH_HANGAR), 200);
  }

  @Test
  void theResultCarriesTheRouteAndFiguresOfTheWeb() throws Exception {
    TradeRoute found = new RandomRoutes().route();
    RouteBase base = started(jobs, found);

    MockHttpServletResponse answer = world.read(JOBS + base.jobId(), PLAN);

    JsonNode route = assertAnswers(answer, 200).at("/result/routes/0");
    ExchangePublishedSchemas.assertMatches(JOB_SCHEMA, answer.getContentAsString(), "the job");
    assertThat(route.path("index").asInt()).isZero();
    assertThat(route.path("profit").asLong()).isEqualTo(whole(found.profit()));
    assertCautious(route, found.cautious());
    for (int index = 0; index < found.ships().size(); index++) {
      assertCautious(route.path("ships").path(index), found.ships().get(index).cautious());
    }
    assertCautious(route.at("/change/before"), found.change().before().cautious());
    assertThat(route.path("stops").size()).isEqualTo(found.stops().size());
    assertThat(route.path("legs").size()).isEqualTo(found.legs().size());
    assertThat(route.path("lots").size()).isEqualTo(found.lots().size());
    for (int index = 0; index < found.stops().size(); index++) {
      TradeRouteStop stop = found.stops().get(index);
      JsonNode shown = route.path("stops").path(index);
      assertThat(shown.at("/terminal/bt").asString()).isEqualTo(stop.terminalId().toString());
      assertThat(shown.at("/terminal/name").asString()).isEqualTo(stop.terminalName());
      assertThat(shown.path("trades").valueStream())
          .extracting(trade -> trade.path("cautiousPrice").asLong())
          .containsExactlyElementsOf(
              stop.trades().stream().map(trade -> whole(trade.cautiousPrice())).toList());
      assertThat(shown.path("violations").size()).isEqualTo(stop.violations().size());
      assertThat(shown.path("loadingModes").values().stream().map(JsonNode::asString))
          .containsExactlyElementsOf(
              stop.loadingModes().stream().map(LoadingMode::name).sorted().toList());
      assertThat(shown.path("autoLoadFee").asLong(-1))
          .isEqualTo(Objects.requireNonNullElse(stop.autoLoadFee(), -1L));
    }
    assertThat(answer.getContentAsString()).doesNotContain("nameDe", "title");
  }

  private static void assertCautious(JsonNode shown, CautiousEarnings found) {
    assertThat(shown.at("/cautious/profit").asLong()).isEqualTo(whole(found.profit()));
    assertThat(shown.at("/cautious/revenue").asLong()).isEqualTo(whole(found.revenue()));
    assertThat(shown.at("/cautious/profitPerHour").asLong())
        .isEqualTo(whole(found.profitPerHour()));
  }

  private static long whole(BigDecimal amount) {
    return amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
  }

  @Test
  void stoppingAnEndedJobAnswersItsState() throws Exception {
    RouteBase base = started(jobs, new RandomRoutes().route());

    JsonNode stopped = assertAnswers(world.send(JOBS + base.jobId() + "/stop", "", PLAN), 200);

    assertThat(stopped.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(stopped.at("/result/routes").size()).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"ships\":[]}",
        "{\"ships\":[%s],\"maxStops\":1}",
        "{\"ships\":[%s],\"plannedRuns\":0}",
        "{\"ships\":[%s],\"safetyMarginPercent\":-1}",
        "{\"ships\":[%s],\"safetyMarginPercent\":26}",
        "{\"ships\":[%s],\"safetyMarginPercent\":-0.5}",
        "{\"ships\":[%s],\"safetyMarginPercent\":4.5}",
        "{\"ships\":[%s],\"safetyMarginPercent\":25.9}",
        "{\"ships\":[%s],\"objective\":\"FASTEST\"}",
        "{\"ships\":[%s],\"timeLimitMinutes\":30}",
        "{\"ships\":[%s],\"offers\":{\"maxDanger\":2.3}}",
        "{\"ships\":[%s],\"offers\":{\"minAvailabilityPercent\":15}}",
        "{\"ships\":[%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s]}",
        "{\"ships\":[%s],\"startTerminal\":{\"name\":\"Area 18\"}}",
        "{\"ships\":[%s],\"objective\":\"CHEAPEST\"}",
        "{\"ships\":[%s],\"stopTimes\":{\"stopOverheads\":{\"city\":121}}}",
        "{\"ships\":[%s],\"stopTimes\":{\"convoySurcharges\":{\"other\":-1}}}"
      })
  void aRequestTheWebRefusesStartsNoJob(String body) throws Exception {
    JsonNode problem = assertAnswers(search(body.replace("%s", ship())), 400);

    assertThat(problem.path("code").asString())
        .isIn("VALIDATION_FAILED", "CONSTRAINT_VIOLATION", "BAD_REQUEST");
  }

  @Test
  void aShipThatCannotFlyTheRouteNamesItsReason() throws Exception {
    String ship = "{\"ships\":[{\"shipType\":{\"bt\":\"%s\"},\"reservedScu\":%d}]}";

    assertRefused(
        search(ship.formatted(hauler, 5_000)), 400, "TRADE_ROUTE_SHIP_RESERVE_ABOVE_CAPACITY");
    assertRefused(search(ship.formatted(world.shipType(0), 0)), 400, "TRADE_ROUTE_SHIP_NO_CARGO");
  }

  @Test
  void moreStopsThanTheSearchLimitHaveACodeOfTheirOwn() throws Exception {
    assertRefused(
        search("{\"ships\":[%s],\"maxStops\":11}".formatted(ship())),
        400,
        "TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          "startTerminal":{"uexId":2000000001}               | /startTerminal
          "forcedTerminals":[{"bt":"%s"}]                    | /forcedTerminals/0
          "places":{"starSystems":[{"uexId":2000000001}]}    | /places/starSystems/0
          "avoided":{"starSystems":[{"uexId":2000000001}]}   | /avoided/starSystems/0
          "commodities":{"excluded":[{"uexId":2000000001}]}  | /commodities/excluded/0
          "commodities":{"categories":[{"bt":"%s"}]}         | /commodities/categories/0
          """)
  void theFirstUnknownReferenceIsNamedByItsPointer(String member, String pointer) throws Exception {
    String body =
        "{\"ships\":[%s],%s}".formatted(ship(), member.replace("%s", new UUID(7, 7).toString()));

    JsonNode problem = assertRefused(search(body), 400, "TRADE_ROUTE_UNKNOWN_REFERENCE");

    assertThat(problem.path("pointer").asString()).isEqualTo(pointer);
  }

  @Test
  void anUnknownShipTypeOrDriveIsNamedInItsShip() throws Exception {
    assertThat(
            assertRefused(
                    search(
                        "{\"ships\":[%s,{\"shipType\":{\"uexId\":2000000001}}]}".formatted(ship())),
                    400,
                    "TRADE_ROUTE_UNKNOWN_REFERENCE")
                .path("pointer")
                .asString())
        .isEqualTo("/ships/1/shipType");
    assertThat(
            assertRefused(
                    search(
                        ("{\"ships\":[{\"shipType\":{\"bt\":\"%s\"},"
                                + "\"quantumDrive\":{\"bt\":\"%s\"}}]}")
                            .formatted(hauler, new UUID(7, 8))),
                    400,
                    "TRADE_ROUTE_UNKNOWN_REFERENCE")
                .path("pointer")
                .asString())
        .isEqualTo("/ships/0/quantumDrive");
  }

  @Test
  void aHangarShipNeedsTheHangarScope() throws Exception {
    String unknown = "{\"ships\":[{\"hangarShip\":\"%s\"}]}".formatted(new UUID(7, 9));
    assertRefused(search(unknown), 403, "SCOPE_MISSING");

    assertThat(
            assertRefused(
                    world.send(SEARCH, unknown, WITH_HANGAR), 400, "TRADE_ROUTE_UNKNOWN_REFERENCE")
                .path("pointer")
                .asString())
        .isEqualTo("/ships/0/hangarShip");
  }

  @Test
  void theRequestAJobShowsStartsTheSameSearchAgain() throws Exception {
    JsonNode first =
        assertAnswers(
            search(
                ("{\"ships\":[%s],\"maxStops\":3,\"roundTrip\":true,\"objective\":\"MAX_PROFIT\","
                        + "\"offers\":{\"maxDanger\":3.5}}")
                    .formatted(ship())),
            202);

    JsonNode second = assertAnswers(search(first.path("request").toString()), 202);

    assertThat(second.path("request")).isEqualTo(first.path("request"));
  }

  @Test
  void aRequestWithStopTimesOfItsOwnIsComputedWithThem() throws Exception {
    String times =
        "{\"stopOverheads\":{\"spaceStation\":1,\"city\":2,\"outpost\":3,\"other\":4},"
            + "\"convoySurcharges\":{\"city\":0}}";

    JsonNode job =
        assertAnswers(search("{\"ships\":[%s],\"stopTimes\":%s}".formatted(ship(), times)), 202);

    assertThat(storedRequest(job).stopTimes())
        .isEqualTo(
            new RouteStopTimes(new KindMinutes(1, 3, 2, 4), new KindMinutes(null, null, 0, null)));
    assertThat(job.at("/request/stopTimes").toString()).isEqualTo(times);
  }

  private RouteRequest storedRequest(@NotNull JsonNode job) {
    return jobs.read(
            UUID.fromString(job.path("id").asString()),
            new JobOwner(world.member(), new RouteJobChannel(world.client())))
        .request();
  }

  private MockHttpServletResponse search(@NotNull String body) throws Exception {
    return world.send(SEARCH, body, PLAN);
  }

  private String ship() {
    return "{\"shipType\":{\"bt\":\"%s\"}}".formatted(hauler);
  }

  private RouteBase started(@NotNull RouteJobs jobs, @NotNull TradeRoute route) {
    return JobsForSaving.ended(
        jobs, new JobOwner(world.member(), new RouteJobChannel(world.client())), route);
  }

  private JsonNode ended(@NotNull String id) {
    return await()
        .pollInSameThread()
        .until(
            () -> assertAnswers(world.read(JOBS + id, PLAN), 200),
            job -> !job.path("endedAt").isNull());
  }

  private static void assertExpired(@NotNull MockHttpServletResponse response) throws Exception {
    assertRefused(response, 404, "TRADE_ROUTE_JOB_EXPIRED");
    assertThat(response.getHeader(HttpHeaders.RETRY_AFTER)).isNull();
  }
}
