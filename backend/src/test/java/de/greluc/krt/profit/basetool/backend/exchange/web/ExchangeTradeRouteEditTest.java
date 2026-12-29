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

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.PATH;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.PLAN;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertAnswers;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/** Trade routes edited by an exchange client on real market rows (REQ-TXCH-015, REQ-TXCH-016). */
@SpringBootTest
class ExchangeTradeRouteEditTest {

  private static final String JOBS = "/jobs/";

  @Autowired private WebApplicationContext context;
  @Autowired private RouteJobs jobs;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;
  private CommittedTradeMarket market;
  private UUID hauler;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
    market = new CommittedTradeMarket(context, committed);
    hauler = world.shipType(100);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void aPlanWithoutABaseHasNoDiffAndServesAsBase() throws Exception {
    JsonNode planned = planned(market.a, market.c);

    JsonNode route = route(planned);
    assertThat(planned.path("kind").asString()).isEqualTo("REPLAN");
    assertThat(terminals(route)).containsExactly(market.a, market.c);
    assertThat(route.path("index").asInt()).isZero();
    assertThat(route.path("profit").asLong()).isEqualTo(7_000);
    assertThat(route.path("change").isNull()).isTrue();

    JsonNode longer = step("replan", base(planned) + stops(market.a, market.b, market.c));

    assertThat(terminals(route(longer))).containsExactly(market.a, market.b, market.c);
    assertThat(route(longer).at("/change/keptPlan").asBoolean()).isFalse();
    assertThat(route(longer).at("/change/before/profit").asLong()).isEqualTo(7_000);
    assertThat(texts(route(longer).at("/stops/1/markers"))).contains("INSERTED", "PINNED");
    JsonNode again = step("replan", base(longer));
    assertThat(terminals(route(again))).containsExactly(market.a, market.b, market.c);
    assertThat(route(again).path("lots")).isEqualTo(route(longer).path("lots"));
  }

  @Test
  void aReorderedSequenceYieldsTheMovedAndTheRemovedStops() throws Exception {
    JsonNode planned = planned(market.a, market.b, market.c);

    JsonNode moved = step("replan", base(planned) + stops(market.a, market.c, market.b));
    JsonNode shorter = step("replan", base(moved) + stops(market.a, market.c));

    assertThat(terminals(route(moved))).containsExactly(market.a, market.c, market.b);
    assertThat(statuses(route(moved))).isNotEmpty();
    assertThat(texts(route(shorter).path("removedTerminalBts")))
        .containsExactly(market.b.toString());
  }

  @Test
  void aMarkListReplacesTheMarksOfTheBase_andNoListKeepsThem() throws Exception {
    JsonNode planned = planned(market.a, market.c);
    String mark =
        ",\"marks\":[{\"terminal\":{\"bt\":\"%s\"},\"commodity\":{\"bt\":\"%s\"},"
            + "\"side\":\"SALE\",\"remainingScu\":40}]";

    JsonNode kept =
        step("replan", base(planned) + mark.formatted(market.c, market.ore) + ",\"mode\":\"KEEP\"");
    JsonNode unmentioned = step("replan", base(kept));
    JsonNode cleared = step("replan", base(kept) + ",\"marks\":[]");

    assertThat(route(kept).at("/change/keptPlan").asBoolean()).isTrue();
    assertThat(statuses(route(kept))).containsExactly("REDUCED");
    assertThat(route(kept).at("/marks/0/remainingScu").asInt()).isEqualTo(40);
    assertThat(route(kept).at("/lots/0/scuPerShip/0").asInt()).isEqualTo(40);
    assertThat(route(unmentioned).path("marks")).isEqualTo(route(kept).path("marks"));
    assertThat(route(cleared).path("marks").size()).isZero();
  }

  @Test
  void theEarlierCargoIsHeldForAnAppendedStopOnly() throws Exception {
    JsonNode planned = planned(market.a, market.c);
    String hold = ",\"priorCargo\":\"HOLD\"";

    JsonNode appended = step("replan", base(planned) + stops(market.a, market.c, market.d) + hold);

    assertThat(terminals(route(appended))).containsExactly(market.a, market.c, market.d);
    assertRefused(
        start("replan", base(planned) + stops(market.a, market.b, market.c) + hold),
        400,
        "TRADE_ROUTE_HOLD_NOT_ALLOWED");
  }

  @Test
  void candidatesAndThePlanBeforeAnEditShowBothProfitsInShipOrder() throws Exception {
    String convoy =
        "\"request\":{\"ships\":[%s,{\"shipType\":{\"bt\":\"%s\"},\"reservedScu\":50}],"
                .formatted(ship(), hauler)
            + "\"objective\":\"MAX_PROFIT\"}";
    JsonNode planned = step("replan", convoy + stops(market.a, market.b));

    JsonNode candidates =
        step("candidates", base(planned) + ",\"position\":2").at("/result/candidates");
    JsonNode best = candidates.at("/upToHere/0");
    assertThat(best.at("/stop/terminal/bt").asString()).isEqualTo(market.c.toString());
    assertThat(best.at("/figures/profitPerShip").valueStream().map(JsonNode::asLong))
        .containsExactly(8_000L, 4_000L);
    assertThat(best.at("/figures/cautiousProfitPerShip").valueStream().map(JsonNode::asLong))
        .containsExactly(6_100L, 3_050L);
    assertThat(candidates.at("/now/cautiousProfitPerShip").valueStream().map(JsonNode::asLong))
        .containsExactly(3_750L, 1_875L);

    JsonNode changed = step("replan", base(planned) + stops(market.a, market.c));
    JsonNode before = route(changed).at("/change/before");
    assertThat(before.path("profitPerShip").valueStream().map(JsonNode::asLong))
        .containsExactly(5_000L, 2_500L);
    assertThat(before.path("cautiousProfitPerShip").valueStream().map(JsonNode::asLong))
        .containsExactly(3_750L, 1_875L);
  }

  @Test
  void candidatesCarryBothKeysAndAreNoBase() throws Exception {
    market.buyAt(market.d, market.gas, "40");
    JsonNode planned = planned(market.a, market.b);

    JsonNode offered = step("candidates", base(planned) + ",\"position\":2");

    JsonNode candidates = offered.at("/result/candidates");
    assertThat(candidates.at("/now/profit").asLong()).isEqualTo(5_000);
    assertThat(candidates.at("/now/cautious/profit").asLong()).isEqualTo(3_750);
    JsonNode onward = candidates.at("/withOnwardFlight/0/onward");
    assertThat(onward.path("cautiousProfit").asLong())
        .isPositive()
        .isLessThan(onward.path("profit").asLong());
    assertThat(candidates.path("upToHere").size()).isPositive();
    assertThat(candidates.path("withOnwardFlight").isArray()).isTrue();
    assertThat(candidates.path("forced").size()).isZero();
    assertThat(candidates.at("/upToHere/0/rank").asInt()).isEqualTo(1);
    assertThat(offered.at("/result/routes").size()).isZero();
    assertRefused(start("replan", base(offered)), 409, "TRADE_ROUTE_BASE_NOT_USABLE");
  }

  @Test
  void aRouteBuiltByHandStartsWithTheCandidatesOfItsStart() throws Exception {
    String request = "\"request\":{\"ships\":[%s]%s},\"stops\":[%s]%s";
    String from = ",\"startTerminal\":{\"bt\":\"%s\"}".formatted(market.a);

    JsonNode offered =
        step(
            "candidates",
            request.formatted(ship(), from, stop(market.a), ",\"position\":1")
                + ",\"soldCommodity\":{\"bt\":\"%s\"}".formatted(market.ore));

    JsonNode candidates = offered.at("/result/candidates");
    assertThat(candidates.path("now").isNull()).isTrue();
    assertThat(
            StreamSupport.stream(candidates.path("upToHere").spliterator(), false)
                .map(candidate -> UUID.fromString(candidate.at("/stop/terminal/bt").asString())))
        .containsExactlyInAnyOrder(market.b, market.c, market.d);
    assertRefused(
        start("candidates", request.formatted(ship(), "", "", ",\"position\":1")),
        400,
        "TRADE_ROUTE_BUILD_START_INVALID");
  }

  @Test
  void anAlternativeIsListedAndTaken() throws Exception {
    JsonNode planned = planned(market.a, market.c);
    JsonNode reduced =
        step(
            "replan",
            base(planned)
                + ",\"marks\":[{\"terminal\":{\"bt\":\"%s\"},\"commodity\":{\"bt\":\"%s\"},\"side\":\"SALE\",\"remainingScu\":40}]"
                    .formatted(market.c, market.ore)
                + ",\"mode\":\"KEEP\"");

    JsonNode offered = step("alternatives", base(reduced) + ",\"stop\":0");

    JsonNode first = offered.at("/result/alternatives/0");
    assertThat(first.at("/commodity/bt").asString()).isEqualTo(market.gas.toString());
    assertThat(first.path("scu").asInt()).isEqualTo(60);
    assertThat(first.path("purchasePrice").asLong()).isEqualTo(50);
    assertThat(first.path("cautiousPurchasePrice").asLong()).isEqualTo(53);
    assertThat(first.path("salePrice").asLong()).isEqualTo(80);
    assertThat(first.path("cautiousSalePrice").asLong()).isEqualTo(76);
    assertThat(first.path("profit").asLong()).isEqualTo(1_800);
    assertThat(first.path("cautiousProfit").asLong()).isEqualTo(1_410);
    JsonNode taken =
        step(
            "replan",
            base(reduced)
                + ",\"taken\":[{\"commodity\":{\"bt\":\"%s\"},\"buyStop\":0,\"sellStop\":1,\"scu\":60}]"
                    .formatted(market.gas));
    assertThat(statuses(route(taken))).containsExactlyInAnyOrder("UNCHANGED", "NEW");
    assertThat(route(taken).path("profit").asLong()).isEqualTo(4_600);
    assertRefused(
        start(
            "replan",
            base(reduced)
                + ",\"taken\":[{\"commodity\":{\"bt\":\"%s\"},\"buyStop\":0,\"sellStop\":1,\"scu\":1}]"
                    .formatted(UUID.randomUUID())),
        409,
        "TRADE_ROUTE_PATH_NOT_FITTING");
  }

  @Test
  void anOptimisedRouteKeepsItsPinnedStop() throws Exception {
    JsonNode planned = planned(market.a, market.b);

    JsonNode optimised =
        step(
            "optimise",
            base(planned)
                + ",\"stops\":[{\"terminal\":{\"bt\":\"%s\"},\"pinned\":true},%s]"
                    .formatted(market.a, stop(market.b)));

    assertThat(optimised.path("kind").asString()).isEqualTo("OPTIMISE");
    assertThat(terminals(route(optimised)).getFirst()).isEqualTo(market.a);
    assertThat(route(optimised).path("profit").asLong())
        .isGreaterThanOrEqualTo(route(planned).path("profit").asLong());
    assertThat(optimised.at("/result/routes").size()).isEqualTo(1);
  }

  @Test
  void aBaseOfAnotherChannelAnswersAsAnExpiredOne() throws Exception {
    RouteBase web =
        JobsForSaving.ended(
            jobs, new JobOwner(world.member(), RouteJobChannel.WEB), new RandomRoutes().route());
    JsonNode own = planned(market.a, market.c);
    String other = world.client("tr-other-" + UUID.randomUUID().toString().substring(0, 8));

    for (String step : List.of("replan", "optimise")) {
      assertRefused(start(step, "\"base\":" + baseOf(web.jobId())), 404, "TRADE_ROUTE_JOB_EXPIRED");
      assertRefused(
          start(step, "\"base\":" + baseOf(UUID.randomUUID())), 404, "TRADE_ROUTE_JOB_EXPIRED");
    }
    assertRefused(
        world.perform(
            post(PATH + JOBS + "replan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{" + base(own) + "}"),
            world.member(),
            other,
            PLAN),
        404,
        "TRADE_ROUTE_JOB_EXPIRED");
    assertRefused(
        start(
            "replan",
            "\"base\":{\"jobId\":\"%s\",\"routeIndex\":1}".formatted(own.path("id").asString())),
        409,
        "TRADE_ROUTE_BASE_NOT_USABLE");
  }

  @Test
  void aStepThatDoesNotFitIsRefusedByItsCode() throws Exception {
    JsonNode planned = planned(market.a, market.c);

    assertRefused(
        start("replan", base(planned) + stops(market.a)), 400, "TRADE_ROUTE_STOPS_INVALID");
    assertRefused(
        start("replan", base(planned) + stops(market.a, market.a)),
        400,
        "TRADE_ROUTE_STOPS_INVALID");
    assertRefused(
        start("candidates", base(planned) + ",\"position\":9"),
        400,
        "TRADE_ROUTE_POSITION_INVALID");
    assertRefused(
        start("alternatives", base(planned) + ",\"stop\":9"), 400, "TRADE_ROUTE_POSITION_INVALID");
    assertRefused(
        start(
            "replan",
            base(planned)
                + ",\"marks\":[{\"terminal\":{\"bt\":\"%s\"},\"commodity\":{\"bt\":\"%s\"},\"side\":\"SALE\",\"remainingScu\":0}]"
                    .formatted(market.d, market.ore)),
        400,
        "TRADE_ROUTE_MARK_INVALID");
    assertThat(
            assertRefused(
                    start(
                        "replan",
                        base(planned)
                            + ",\"stops\":[%s,{\"terminal\":{\"uexId\":2000000001}}]"
                                .formatted(stop(market.a))),
                    400,
                    "TRADE_ROUTE_UNKNOWN_REFERENCE")
                .path("pointer")
                .asString())
        .isEqualTo("/stops/1/terminal");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "\"priorCargo\":\"HOLD\",\"mode\":\"KEEP\"",
        "\"mode\":\"REPLAN\",\"taken\":[%s]",
        "\"priorCargo\":\"HOLD\",\"taken\":[%s]"
      })
  void aStepAsksForOneThing(String members) throws Exception {
    String taken =
        "{\"commodity\":{\"bt\":\"%s\"},\"buyStop\":0,\"sellStop\":1,\"scu\":1}"
            .formatted(market.gas);

    JsonNode problem =
        assertAnswers(
            start(
                "replan",
                "\"base\":" + baseOf(UUID.randomUUID()) + "," + members.replace("%s", taken)),
            400);

    assertThat(problem.path("code").asString()).isIn("VALIDATION_FAILED", "CONSTRAINT_VIOLATION");
  }

  @Test
  void aReplacedRequestIsCheckedAsInASearch() throws Exception {
    JsonNode planned = planned(market.a, market.c);

    assertRefused(
        start(
            "replan",
            base(planned)
                + ",\"request\":{\"ships\":[{\"hangarShip\":\"%s\"}]}"
                    .formatted(UUID.randomUUID())),
        403,
        "SCOPE_MISSING");
    assertThat(
            assertRefused(
                    start(
                        "replan",
                        base(planned)
                            + ",\"request\":{\"ships\":[{\"shipType\":{\"uexId\":2000000001}}]}"),
                    400,
                    "TRADE_ROUTE_UNKNOWN_REFERENCE")
                .path("pointer")
                .asString())
        .isEqualTo("/request/ships/0/shipType");
    JsonNode twice =
        step(
            "replan",
            base(planned)
                + ",\"request\":{\"ships\":[{\"shipType\":{\"bt\":\"%s\"},\"count\":2}]}"
                    .formatted(hauler));
    assertThat(route(twice).path("profit").asLong()).isEqualTo(14_000);
    assertThat(terminals(route(twice))).containsExactly(market.a, market.c);
  }

  @NotNull
  private JsonNode planned(@NotNull UUID... terminals) throws Exception {
    return step("replan", "\"request\":{\"ships\":[%s]}".formatted(ship()) + stops(terminals));
  }

  @NotNull
  private MockHttpServletResponse start(@NotNull String step, @NotNull String members)
      throws Exception {
    return world.send(JOBS + step, "{" + members + "}", PLAN);
  }

  @NotNull
  private JsonNode step(@NotNull String step, @NotNull String members) throws Exception {
    String id = assertAnswers(start(step, members), 202).path("id").asString();
    await()
        .pollInSameThread()
        .until(() -> !assertAnswers(world.read(JOBS + id, PLAN), 200).path("endedAt").isNull());
    MockHttpServletResponse answer = world.read(JOBS + id, PLAN);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-job.schema.json", answer.getContentAsString(), step);
    JsonNode job = assertAnswers(answer, 200);
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED");
    return job;
  }

  @NotNull
  private String ship() {
    return "{\"shipType\":{\"bt\":\"%s\"}}".formatted(hauler);
  }

  @NotNull
  private static String base(@NotNull JsonNode job) {
    return "\"base\":" + baseOf(UUID.fromString(job.path("id").asString()));
  }

  @NotNull
  private static String baseOf(@NotNull UUID job) {
    return "{\"jobId\":\"%s\",\"routeIndex\":0}".formatted(job);
  }

  @NotNull
  private static String stops(@NotNull UUID... terminals) {
    return Arrays.stream(terminals)
        .map(ExchangeTradeRouteEditTest::stop)
        .collect(Collectors.joining(",", ",\"stops\":[", "]"));
  }

  @NotNull
  private static String stop(@NotNull UUID terminal) {
    return "{\"terminal\":{\"bt\":\"%s\"}}".formatted(terminal);
  }

  @NotNull
  private static JsonNode route(@NotNull JsonNode job) {
    JsonNode route = job.at("/result/routes/0");
    assertThat(route.isObject()).as(job.toString()).isTrue();
    return route;
  }

  @NotNull
  private static List<UUID> terminals(@NotNull JsonNode route) {
    return StreamSupport.stream(route.path("stops").spliterator(), false)
        .map(stop -> UUID.fromString(stop.at("/terminal/bt").asString()))
        .toList();
  }

  @NotNull
  private static List<String> statuses(@NotNull JsonNode route) {
    return StreamSupport.stream(route.at("/change/lines").spliterator(), false)
        .map(line -> line.path("status").asString())
        .toList();
  }

  @NotNull
  private static List<String> texts(@NotNull JsonNode values) {
    return StreamSupport.stream(values.spliterator(), false).map(JsonNode::asString).toList();
  }
}
