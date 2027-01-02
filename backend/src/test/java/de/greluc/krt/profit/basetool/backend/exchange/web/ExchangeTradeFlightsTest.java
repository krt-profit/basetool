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
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.READ;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertAnswers;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertNamesFlownDrives;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertRefused;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.frozenShips;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarRequest;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarShips;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/** The member's personal flight for an exchange client on real market rows (REQ-TXCH-018). */
@SpringBootTest
class ExchangeTradeFlightsTest {

  private static final String FLIGHT = "/flight";
  private static final String HISTORY = FLIGHT + "/history";
  private static final String JOBS = "/jobs/";
  private static final String FLY = ExchangeCapability.TRADE_ROUTES_FLY.getScope();
  private static final String WITH_HANGAR = FLY + "," + HANGAR;

  @Autowired private WebApplicationContext context;
  @Autowired private RouteJobs jobs;
  @Autowired private FlightStarting starting;
  @Autowired private FlightChanges changes;
  @Autowired private SquadronRepository squadrons;
  @Autowired private JdbcTemplate jdbc;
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
  void aFlightIsStartedFlownTickedAndFinished() throws Exception {
    assertRefused(world.read(FLIGHT, FLY), 404, "TRADE_ROUTE_NO_FLIGHT");
    JsonNode started = started();
    String flight = started.path("id").asString();
    assertThat(started.path("source").asString()).isEqualTo("COMPUTED");
    assertThat(started.at("/route/profit").asLong()).isEqualTo(7_000);
    assertThat(started.at("/route/cautious/profit").asLong()).isEqualTo(5_650);
    assertThat(started.path("planned").asLong()).isEqualTo(7_000);
    assertThat(started.path("cautiousPlanned").asLong()).isEqualTo(5_650);
    assertThat(started.path("loadingJobs").size()).isEqualTo(2);
    assertThat(started.at("/loadingJobs/0/commodity/bt").asString())
        .isEqualTo(market.ore.toString());

    JsonNode bought = flight(tick(started, 0, ",\"actualScu\":100,\"actualPrice\":100"), 200);
    assertThat(bought.at("/shipStates/0/aboard/0/scu").asInt()).isEqualTo(100);
    assertThat(bought.path("aboardValue").asLong()).isEqualTo(10_000);
    assertThat(bought.path("change").isNull()).as("as planned, nothing is planned anew").isTrue();
    assertThat(bought.path("routeCounter").asLong())
        .isEqualTo(started.path("routeCounter").asLong());
    flight(send("/position", step(flight, 0, 1, 0)), 200);
    JsonNode arrived = flight(send("/position", step(flight, 1, 2, 1)), 200);
    assertThat(flight(send("/position", step(flight, 1, 2, 1)), 200))
        .as("a repeated step")
        .isEqualTo(arrived);
    assertThat(arrived.path("step").asInt()).isEqualTo(2);
    JsonNode sold = flight(tick(arrived, 1, ""), 200);
    assertThat(sold.path("earned").asLong()).isEqualTo(7_000);
    assertThat(sold.path("cautiousPlanned").asLong(-1)).isZero();
    JsonNode ended = assertAnswers(send("/finish", counter(sold)), 200);

    assertRefused(world.read(FLIGHT, FLY), 404, "TRADE_ROUTE_NO_FLIGHT");
    JsonNode entry = history().at("/items/0");
    assertThat(entry.path("id").asString()).isEqualTo(ended.path("historyId").asString());
    assertThat(entry.path("outcome").asString()).isEqualTo("FINISHED");
    assertThat(entry.path("earned").asLong()).isEqualTo(7_000);
    assertThat(entry.path("figuresWithheld").asBoolean()).isFalse();
    String delete = "/history/" + ended.path("historyId").asString() + "/delete";
    assertAnswers(send(delete, "{}"), 200);
    assertRefused(send(delete, "{}"), 404, "TRADE_ROUTE_NO_FLIGHT");
    assertThat(history().path("items").isEmpty()).isTrue();
  }

  @Test
  void jobAndFlightTellTheLastPriceSyncOfTheirData() throws Exception {
    String syncedAt = world.syncPrices().toString();
    String planned = planned();
    assertThat(assertAnswers(world.read(JOBS + planned, PLAN), 200).at("/result/dataAt").asString())
        .isEqualTo(syncedAt);
    context.publishEvent(new TravelDataChangedEvent());
    String flight = flight(world.send(FLIGHT, start(planned), FLY), 201).path("id").asString();
    assertThat(flight(world.read(FLIGHT, FLY), 200).path("dataAt").asString()).isEqualTo(syncedAt);

    jdbc.update(
        "UPDATE trade_route_flight SET data_version = 'gone' WHERE id = ?",
        UUID.fromString(flight));

    assertThat(flight(world.read(FLIGHT, FLY), 200).has("dataAt")).isFalse();
  }

  @Test
  void jobAndFlightTellHowThePricesMoved() throws Exception {
    CommittedTradeMarket.reported(jdbc, market.a, market.ore, "90", "110");

    String planned = planned();
    JsonNode job = assertAnswers(world.read(JOBS + planned, PLAN), 200);
    JsonNode started = flight(world.send(FLIGHT, start(planned), FLY), 201);
    JsonNode seen = flight(world.read(FLIGHT, FLY), 200);

    for (JsonNode route :
        List.of(job.at("/result/routes/0"), started.path("route"), seen.path("route"))) {
      JsonNode moved = route.at("/stops/0/trades/0/priceRange");
      assertThat(moved.path("state").asString()).isEqualTo("MOVED");
      assertThat(moved.path("low").asLong()).isEqualTo(90);
      assertThat(moved.path("high").asLong()).isEqualTo(110);
      assertThat(moved.path("beforePatch").asBoolean(true)).isFalse();
      JsonNode unknown = route.at("/stops/1/trades/0/priceRange");
      assertThat(unknown.path("state").asString()).isEqualTo("UNKNOWN");
      assertThat(unknown.path("low").isNull()).isTrue();
      assertThat(unknown.path("high").isNull()).isTrue();
    }
  }

  @Test
  void aFlightStartedOnTheWebIsNeverReplaced_andGoesOnHere() throws Exception {
    JobOwner web = new JobOwner(world.member(), RouteJobChannel.WEB);
    MemberFlight flown =
        starting.start(
            new FlightWriter(web, FlightDevice.DESKTOP),
            new FlightStartRequest(
                UUID.randomUUID(),
                UUID.fromString(planned(web, 1)),
                0,
                FlightSourceKind.COMPUTED,
                null,
                null,
                null,
                null));

    assertRefused(world.send(FLIGHT, start(planned()), FLY), 409, "TRADE_ROUTE_FLIGHT_RUNNING");

    JsonNode seen = flight(world.read(FLIGHT, FLY), 200);
    assertThat(seen.path("id").asString()).isEqualTo(flown.id().toString());
    JsonNode moved = flight(send("/position", step(flown.id().toString(), 0, 1, 0)), 200);
    assertThat(moved.path("step").asInt()).isEqualTo(1);
    assertThat(changes.show(world.member()))
        .returns(1, flight -> flight.step())
        .returns(world.client(), flight -> flight.lastClient())
        .returns(null, flight -> flight.lastDevice());
  }

  @Test
  void aFlightFromAUnitRouteIsShownWithoutTheRoutesName() throws Exception {
    String flight = started().path("id").asString();
    UUID route = unitRoute();
    jdbc.update(
        "UPDATE trade_route_flight SET source_kind = 'UNIT', source_id = ? WHERE id = ?",
        route,
        UUID.fromString(flight));

    JsonNode seen = flight(world.read(FLIGHT, FLY), 200);

    assertThat(seen.path("source").asString()).isEqualTo("UNIT");
    assertThat(seen.toString()).doesNotContain("Unit haul", route.toString());
  }

  /** Stores a route of a unit the member does not belong to. */
  @NotNull
  private UUID unitRoute() {
    UUID route = UUID.randomUUID();
    String tag = "F" + route.toString().substring(0, 8);
    UUID unit =
        committed.orgUnit(
            OrgUnitFixtures.persistedSquadron(squadrons, "Unit " + tag, tag, null).getId());
    jdbc.update(
        "INSERT INTO trade_route_unit (id, owning_org_unit_id, name, snapshot_at, request, ships,"
            + " route, data_version, title, stop_count, ship_count, profit, cautious_profit)"
            + " VALUES (?, ?, 'Unit haul', now(), '{}', '[]', '{}', 'v1', 'A → C', 2, 1, 10, 9)",
        route,
        unit);
    return route;
  }

  @Test
  void aFlightNamesTheDriveAShipFliesWith_theChosenOneFirst() throws Exception {
    UUID own = UUID.randomUUID();
    UUID chosen = UUID.randomUUID();
    List<RouteShipEntry> ships = frozenShips(hauler, own, chosen);
    RouteJob plan = jobs.read(UUID.fromString(planned(client(), ships.size())), client());
    RouteBase frozen =
        JobsForSaving.ended(
            jobs,
            client(),
            plan.result().routes().getFirst(),
            plan.request().withShips(ships),
            plan.ships());

    flight(world.send(FLIGHT, start(frozen.jobId().toString()), FLY), 201);

    assertNamesFlownDrives(flight(world.read(FLIGHT, FLY), 200), own, chosen);
  }

  @Test
  void aStaleClientChangesNothingOfANewerFlight() throws Exception {
    JsonNode first = started();
    assertAnswers(send("/abandon", counter(first)), 200);
    JsonNode second = started();

    assertRefused(
        send("/position", step(first.path("id").asString(), 0, 1, 0)),
        404,
        "TRADE_ROUTE_NO_FLIGHT");
    for (String write : List.of("/undo", "/redo", "/finish", "/abandon")) {
      assertRefused(send(write, counter(first)), 404, "TRADE_ROUTE_NO_FLIGHT");
    }
    assertRefused(send("/marks", marks(first, 40)), 404, "TRADE_ROUTE_NO_FLIGHT");
    assertRefused(tick(first, 0, ""), 404, "TRADE_ROUTE_NO_FLIGHT");

    assertThat(flight(world.read(FLIGHT, FLY), 200)).isEqualTo(second);
  }

  @Test
  void aStepThatLandsAfterTheConvoyCameBackMovesNothing() throws Exception {
    String flight = started().path("id").asString();
    String late = step(flight, 0, 1, 0);
    JsonNode moved = flight(send("/position", late), 200);
    assertThat(flight(send("/position", late), 200)).as("repeated at once").isEqualTo(moved);
    int seen = moved.path("stepCounter").asInt();
    JsonNode back = flight(send("/position", step(flight, 1, 0, seen)), 200);

    assertRefused(send("/position", late), 409, "OPTIMISTIC_LOCK");

    assertThat(flight(world.read(FLIGHT, FLY), 200)).isEqualTo(back);
    assertThat(back.path("step").asInt()).isZero();
    assertThat(back.path("stepCounter").asInt()).isEqualTo(2);
  }

  @Test
  void aRepeatedStartAnswersItsFlight_andStartsNothingOnceThatEnded() throws Exception {
    UUID startId = UUID.randomUUID();
    String start = start(startId, planned());
    String afterTheJobExpired = start(startId, UUID.randomUUID().toString());
    String flight = flight(world.send(FLIGHT, start, FLY), 201).path("id").asString();
    JsonNode moved = flight(send("/position", step(flight, 0, 1, 0)), 200);

    assertThat(flight(world.send(FLIGHT, start, FLY), 201)).isEqualTo(moved);
    assertThat(flight(world.send(FLIGHT, afterTheJobExpired, FLY), 201)).isEqualTo(moved);
    assertAnswers(send("/abandon", counter(moved)), 200);

    assertRefused(world.send(FLIGHT, start, FLY), 409, "TRADE_ROUTE_FLIGHT_START_USED");
    assertRefused(
        world.send(FLIGHT, afterTheJobExpired, FLY), 409, "TRADE_ROUTE_FLIGHT_START_USED");
    assertRefused(world.read(FLIGHT, FLY), 404, "TRADE_ROUTE_NO_FLIGHT");
    assertThat(history().path("items").size()).isOne();
  }

  @Test
  void aRefusedStartKeepsItsId() throws Exception {
    JsonNode running = started();
    UUID startId = UUID.randomUUID();
    String start = start(startId, planned());
    assertRefused(world.send(FLIGHT, start, FLY), 409, "TRADE_ROUTE_FLIGHT_RUNNING");
    assertAnswers(send("/abandon", counter(running)), 200);

    flight(world.send(FLIGHT, start, FLY), 201);

    assertThat(changes.show(world.member()).startId()).isEqualTo(startId);
  }

  @Test
  void whatLandsAfterAChangeBackChangesNothing() throws Exception {
    JsonNode started = started();
    JsonNode job = flight(tick(started, 0, ""), 200).path("loadingJobs").get(0);
    flight(
        send(
            "/loading-jobs/" + job.path("id").asString(),
            "{\"ticked\":false,\"version\":%d}".formatted(job.path("version").asLong())),
        200);
    JsonNode marked = flight(send("/marks", marks(started, 40)), 200);
    JsonNode undone = flight(send("/undo", counter(marked)), 200);
    JsonNode redone = flight(send("/redo", counter(undone)), 200);
    JsonNode now = flight(send("/undo", counter(redone)), 200);

    assertRefused(tick(started, 0, ""), 409, "OPTIMISTIC_LOCK");
    assertRefused(send("/marks", marks(started, 40)), 409, "OPTIMISTIC_LOCK");
    assertRefused(send("/undo", counter(marked)), 409, "OPTIMISTIC_LOCK");
    assertRefused(send("/redo", counter(undone)), 409, "OPTIMISTIC_LOCK");
    assertRefused(
        world.send(JOBS + "replan", "{\"base\":" + counter(started) + "}", PLAN + "," + FLY),
        409,
        "TRADE_ROUTE_BASE_NOT_USABLE");

    assertThat(flight(world.read(FLIGHT, FLY), 200)).isEqualTo(now);
  }

  @Test
  void anAbandonThatLandsLateEndsAFlightThatWentOn() throws Exception {
    JsonNode started = started();
    flight(tick(started, 0, ""), 200);
    flight(send("/position", step(started.path("id").asString(), 0, 1, 0)), 200);

    assertAnswers(send("/abandon", counter(started)), 200);

    assertThat(history().at("/items/0/outcome").asString()).isEqualTo("ABANDONED");
    assertRefused(send("/abandon", counter(started)), 404, "TRADE_ROUTE_NO_FLIGHT");
  }

  @Test
  void aStaleCounterOrVersionIsAConflict() throws Exception {
    JsonNode started = started();
    JsonNode marked = flight(send("/marks", marks(started, 40)), 200);
    assertThat(marked.path("routeCounter").asLong())
        .isEqualTo(started.path("routeCounter").asLong() + 1);
    assertThat(marked.path("undoSteps").asInt()).isEqualTo(1);
    assertThat(marked.at("/route/marks/0/remainingScu").asInt()).isEqualTo(40);

    assertRefused(send("/marks", marks(started, 20)), 409, "OPTIMISTIC_LOCK");
    assertRefused(send("/abandon", counter(started)), 409, "OPTIMISTIC_LOCK");
    JsonNode undone = flight(send("/undo", counter(marked)), 200);
    assertThat(undone.at("/route/marks").isEmpty()).isTrue();
    assertThat(undone.path("redoSteps").asInt()).isEqualTo(1);
    assertThat(flight(send("/redo", counter(undone)), 200).at("/route/marks").size()).isOne();
    flight(tick(started, 0, ""), 200);
    assertRefused(tick(started, 0, ""), 409, "OPTIMISTIC_LOCK");
  }

  @ParameterizedTest
  @ValueSource(strings = {",\"actualScu\":101", ",\"actualScu\":200000"})
  void moreThanTheHoldTakesIsRefused(String actual) throws Exception {
    JsonNode started = started();

    assertRefused(tick(started, 0, actual), 400, "TRADE_ROUTE_TICK_OUT_OF_BOUNDS");

    assertThat(flight(world.read(FLIGHT, FLY), 200).at("/loadingJobs/0/actualScu").isNull())
        .isTrue();
  }

  @Test
  void aSmallerPurchasePlansTheRestAnewAndNamesTheChange() throws Exception {
    JsonNode started = started();

    JsonNode less = flight(tick(started, 0, ",\"actualScu\":60"), 200);

    assertThat(less.at("/change/before/profit").asLong()).isEqualTo(7_000);
    assertThat(less.at("/shipStates/0/aboard/0/scu").asInt()).isEqualTo(60);
    assertThat(less.path("planned").asLong())
        .as("60 SCU of ore, and gas in the free 40 SCU")
        .isEqualTo(5_400);
    assertThat(flight(world.read(FLIGHT, FLY), 200).path("change").isNull()).isTrue();
  }

  @Test
  void anEditInFlightNeedsTheFlyScopeAndTheCurrentCounter() throws Exception {
    JsonNode started = started();
    String body = "{\"base\":" + counter(started) + "}";

    assertRefused(world.send(JOBS + "replan", body, PLAN), 403, "SCOPE_MISSING");
    JsonNode job = ended(world.send(JOBS + "replan", body, PLAN + "," + FLY));
    assertThat(job.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(flight(world.read(FLIGHT, FLY), 200).path("routeCounter").asLong())
        .isEqualTo(started.path("routeCounter").asLong() + 1);

    assertRefused(
        world.send(JOBS + "replan", body, PLAN + "," + FLY), 409, "TRADE_ROUTE_BASE_NOT_USABLE");
    String both =
        "{\"base\":{\"jobId\":\"%s\",\"routeIndex\":0,\"flightId\":\"%s\",\"routeCounter\":0}}"
            .formatted(UUID.randomUUID(), started.path("id").asString());
    assertAnswers(world.send(JOBS + "replan", both, PLAN + "," + FLY), 400);
  }

  @Test
  void aJobThatFoundTheFlightChangedSaysSo_andHasNoResult() throws Exception {
    JobOwner client = new JobOwner(world.member(), new RouteJobChannel(world.client()));
    UUID id = JobsForSaving.refused(jobs, client, TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED);

    MockHttpServletResponse answer = world.read(JOBS + id, PLAN);

    JsonNode job = assertAnswers(answer, 200);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-job.schema.json", answer.getContentAsString(), "the job");
    assertThat(job.path("status").asString()).isEqualTo("FLIGHT_CHANGED");
    assertThat(job.path("result").isNull()).isTrue();
  }

  @Test
  void aFlightCountingAStoredLoadoutIsClosed_andItsEntryHasNoFigures() throws Exception {
    JobOwner web = new JobOwner(world.member(), RouteJobChannel.WEB);
    RouteJobShip outfitted =
        new RouteJobShip(
            hauler,
            UUID.randomUUID(),
            64,
            new RouteShipValues(64, List.of(), false, null),
            new RouteJobLoadout(UUID.randomUUID(), false, List.of()));
    RouteBase source =
        JobsForSaving.ended(
            jobs, web, new RandomRoutes().route(), JobsForSaving.REQUEST, List.of(outfitted));
    MemberFlight flown =
        starting.start(
            FlightWriter.of(web),
            new FlightStartRequest(
                UUID.randomUUID(),
                source.jobId(),
                source.routeIndex(),
                FlightSourceKind.COMPUTED,
                null,
                null,
                null,
                null));
    String id = flown.id().toString();
    String counter =
        "{\"flightId\":\"%s\",\"routeCounter\":%d}".formatted(id, flown.routeCounter());

    assertRefused(world.read(FLIGHT, FLY), 403, "SCOPE_MISSING");
    assertRefused(send("/position", step(id, 0, 1, 0)), 403, "SCOPE_MISSING");
    assertRefused(
        send(
            "/loading-jobs/" + flown.loadingJobs().getFirst().id(),
            "{\"ticked\":true,\"version\":0}"),
        403,
        "SCOPE_MISSING");
    assertRefused(send("/marks", counter.replace("}", ",\"marks\":[]}")), 403, "SCOPE_MISSING");
    for (String write : List.of("/undo", "/redo", "/finish", "/abandon")) {
      assertRefused(send(write, counter), 403, "SCOPE_MISSING");
    }
    assertRefused(
        world.send(JOBS + "replan", "{\"base\":" + counter + "}", PLAN + "," + FLY),
        403,
        "SCOPE_MISSING");
    MemberFlight kept = changes.show(world.member());
    assertThat(kept.step()).isZero();
    assertThat(kept.routeCounter()).isEqualTo(flown.routeCounter());

    UUID entry = context.getBean(FlightEnding.class).abandon(web, flown.id(), flown.routeCounter());
    JsonNode item = history().at("/items/0");
    assertThat(item.path("figuresWithheld").asBoolean()).isTrue();
    assertThat(item.path("earned").isNull()).isTrue();
    assertThat(item.path("planned").isNull()).isTrue();
    assertRefused(send("/history/" + entry + "/delete", "{}"), 403, "SCOPE_MISSING");
  }

  @Test
  void aFlightWithAHangarShipNeedsTheHangarScope_andItsEntryNamesNoShip() throws Exception {
    JobOwner client = new JobOwner(world.member(), new RouteJobChannel(world.client()));
    RouteRequest request = hangarRequest();
    String ship = String.valueOf(request.ships().getFirst().hangarShipId());
    RouteBase source =
        JobsForSaving.ended(
            jobs, client, new RandomRoutes().route(), request, hangarShips(request));
    String start = start(String.valueOf(source.jobId()));

    assertRefused(world.send(FLIGHT, start, FLY), 403, "SCOPE_MISSING");
    assertRefused(world.read(FLIGHT, FLY), 404, "TRADE_ROUTE_NO_FLIGHT");
    JsonNode started = flight(world.send(FLIGHT, start, WITH_HANGAR), 201);

    assertThat(started.at("/request/ships/0/hangarShip").asString()).isEqualTo(ship);
    assertRefused(world.read(FLIGHT, FLY), 403, "SCOPE_MISSING");
    assertRefused(world.send(FLIGHT, start, FLY), 403, "SCOPE_MISSING");
    assertRefused(send("/abandon", counter(started)), 403, "SCOPE_MISSING");
    assertRefused(
        world.send(JOBS + "replan", "{\"base\":" + counter(started) + "}", PLAN + "," + FLY),
        403,
        "SCOPE_MISSING");
    assertThat(flight(world.read(FLIGHT, WITH_HANGAR), 200)).isEqualTo(started);
    assertAnswers(world.send(FLIGHT + "/abandon", counter(started), WITH_HANGAR), 200);
    MockHttpServletResponse entries = world.read(HISTORY, FLY);
    assertThat(assertAnswers(entries, 200).at("/items/0/figuresWithheld").asBoolean()).isTrue();
    assertThat(entries.getContentAsString()).doesNotContain(ship);
  }

  @Test
  void aFlightFromASharedRouteSaysThatItsShipsAreFrozen() throws Exception {
    JobOwner web = new JobOwner(world.member(), RouteJobChannel.WEB);
    assertThat(started().path("frozenShipValues").asBoolean()).isFalse();
    UUID running = changes.show(world.member()).id();
    RouteRequest shared =
        JobsForSaving.REQUEST.withShips(
            List.of(
                new RouteShipEntry(
                    hauler,
                    null,
                    null,
                    null,
                    0,
                    null,
                    null,
                    new RouteShipValues(64, List.of(), false, null))));
    RouteBase source =
        JobsForSaving.ended(jobs, web, new RandomRoutes().route(), shared, JobsForSaving.SHIPS);

    starting.start(
        FlightWriter.of(web),
        new FlightStartRequest(
            UUID.randomUUID(),
            source.jobId(),
            source.routeIndex(),
            FlightSourceKind.SHARED,
            null,
            null,
            running,
            null));

    assertThat(flight(world.read(FLIGHT, FLY), 200).path("frozenShipValues").asBoolean()).isTrue();
  }

  @Test
  void twoClientsTickDifferentJobsAtOnce_andBothSucceed() throws Exception {
    JsonNode started = startedWithTwoShips();

    assertThat(together(() -> tick(started, 0, ""), () -> tick(started, 1, "")))
        .containsExactly(200, 200);

    JsonNode flown = flight(world.read(FLIGHT, FLY), 200);
    assertThat(flown.at("/loadingJobs/0/actualScu").asInt()).isEqualTo(100);
    assertThat(flown.at("/loadingJobs/1/actualScu").asInt()).isEqualTo(100);
  }

  @Test
  void ofTwoTicksOfOneJobAtOnce_oneIsAConflict() throws Exception {
    JsonNode started = started();

    assertThat(
            together(
                () -> tick(started, 0, ",\"actualScu\":60"),
                () -> tick(started, 0, ",\"actualScu\":70")))
        .containsExactlyInAnyOrder(200, 409);
  }

  @Test
  void theSameStepSentTwiceAtOnceMovesTheConvoyOnce() throws Exception {
    String step = step(started().path("id").asString(), 0, 1, 0);

    assertThat(together(() -> send("/position", step), () -> send("/position", step)))
        .containsExactly(200, 200);

    assertThat(flight(world.read(FLIGHT, FLY), 200).path("step").asInt()).isEqualTo(1);
  }

  @Test
  void aStepAndAMarkAtOnceBothSucceed() throws Exception {
    JsonNode started = started();

    assertThat(
            together(
                () -> send("/position", step(started.path("id").asString(), 0, 1, 0)),
                () -> send("/marks", marks(started, 40))))
        .containsExactly(200, 200);

    JsonNode flown = flight(world.read(FLIGHT, FLY), 200);
    assertThat(flown.path("step").asInt()).isEqualTo(1);
    assertThat(flown.at("/route/marks/0/remainingScu").asInt()).isEqualTo(40);
  }

  @Test
  void ofTwoStartsAtOnceOneFlies() throws Exception {
    String first = start(planned());
    String second = start(planned());

    List<MockHttpServletResponse> answers =
        new HeldRows(context)
            .holding(
                List.of(
                    () -> world.send(FLIGHT, first, FLY), () -> world.send(FLIGHT, second, FLY)),
                "SELECT pg_advisory_xact_lock(0x54525346, hashtext(CAST(? AS text)))",
                world.member());

    assertThat(answers)
        .extracting(MockHttpServletResponse::getStatus)
        .containsExactlyInAnyOrder(201, 409);
    assertThat(history().path("items").isEmpty()).isTrue();
  }

  @Test
  void anEditJobOfAFlightTickedMeanwhileEndsAsFlightChanged() throws Exception {
    JsonNode started = started();
    AtomicBoolean laneIsFree = new AtomicBoolean();
    JobOwner other = new JobOwner(world.member(Roles.KRT_MEMBER), RouteJobChannel.WEB);
    JobsForSaving.occupying(jobs, other, laneIsFree::get);
    JobsForSaving.occupying(jobs, other, laneIsFree::get);
    MockHttpServletResponse accepted =
        world.send(JOBS + "replan", "{\"base\":" + counter(started) + "}", PLAN + "," + FLY);

    JsonNode ticked = flight(tick(started, 0, ",\"actualScu\":60"), 200);
    laneIsFree.set(true);

    JsonNode job = ended(accepted);
    assertThat(job.path("status").asString()).isEqualTo("FLIGHT_CHANGED");
    assertThat(job.path("result").isNull()).isTrue();
    assertThat(flight(world.read(FLIGHT, FLY), 200).path("route")).isEqualTo(ticked.path("route"));
  }

  @Test
  void anotherMemberSeesNeitherTheFlightNorTheHistory() throws Exception {
    started();
    UUID stranger = world.member(Roles.KRT_MEMBER);

    assertRefused(
        world.perform(get(PATH + FLIGHT), stranger, world.client(), FLY),
        404,
        "TRADE_ROUTE_NO_FLIGHT");
    assertThat(
            assertAnswers(world.perform(get(PATH + HISTORY), stranger, world.client(), FLY), 200)
                .path("items")
                .isEmpty())
        .isTrue();
  }

  @Test
  void theOtherScopesOfTheFamilyReachNoFlight_andTheToolSwitchClosesIt() throws Exception {
    assertRefused(world.read(FLIGHT, READ + "," + PLAN), 403, "SCOPE_MISSING");
    world.switchTool(false);

    assertRefused(world.read(FLIGHT, FLY), 404, "TRADE_ROUTES_DISABLED");
  }

  /** Sends two requests that overlap for certain and reads their statuses. */
  @NotNull
  private List<Integer> together(
      @NotNull Callable<MockHttpServletResponse> first,
      @NotNull Callable<MockHttpServletResponse> second) {
    return new HeldRows(context)
            .holding(
                List.of(first, second),
                "SELECT id FROM trade_route_flight WHERE user_id = ? FOR UPDATE",
                world.member())
            .stream()
            .map(MockHttpServletResponse::getStatus)
            .toList();
  }

  @NotNull
  private JsonNode started() throws Exception {
    return flight(world.send(FLIGHT, start(planned()), FLY), 201);
  }

  @NotNull
  private JsonNode startedWithTwoShips() throws Exception {
    return flight(world.send(FLIGHT, start(planned(client(), 2)), FLY), 201);
  }

  @NotNull
  private JobOwner client() {
    return new JobOwner(world.member(), new RouteJobChannel(world.client()));
  }

  @NotNull
  private String planned() throws Exception {
    return planned(client(), 1);
  }

  /** Plans one run of ore from A to C and hands the finished route to a channel of the member. */
  @NotNull
  private String planned(@NotNull JobOwner owner, int ships) throws Exception {
    String body =
        """
        {"request":{"ships":[{"shipType":{"bt":"%s"},"count":%d}]},\
        "stops":[{"terminal":{"bt":"%s"}},{"terminal":{"bt":"%s"}}]}\
        """
            .formatted(hauler, ships, market.a, market.c);
    UUID id = UUID.fromString(ended(world.send(JOBS + "replan", body, PLAN)).path("id").asString());
    if (owner.equals(client())) {
      return id.toString();
    }
    RouteJob job = jobs.read(id, client());
    return JobsForSaving.ended(
            jobs, owner, job.result().routes().getFirst(), job.request(), job.ships())
        .jobId()
        .toString();
  }

  @NotNull
  private JsonNode ended(@NotNull MockHttpServletResponse accepted) throws Exception {
    String id = assertAnswers(accepted, 202).path("id").asString();
    await()
        .pollInSameThread()
        .until(() -> !assertAnswers(world.read(JOBS + id, PLAN), 200).path("endedAt").isNull());
    MockHttpServletResponse answer = world.read(JOBS + id, PLAN);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-job.schema.json", answer.getContentAsString(), "the job");
    return assertAnswers(answer, 200);
  }

  @NotNull
  private JsonNode flight(@NotNull MockHttpServletResponse answer, int status) throws Exception {
    JsonNode flight = assertAnswers(answer, status);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-flight.schema.json", answer.getContentAsString(), "the flight");
    return flight;
  }

  @NotNull
  private JsonNode history() throws Exception {
    MockHttpServletResponse answer = world.read(HISTORY, FLY);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-flight-history.schema.json", answer.getContentAsString(), "the history");
    return assertAnswers(answer, 200);
  }

  @NotNull
  private MockHttpServletResponse send(@NotNull String path, @NotNull String body)
      throws Exception {
    return world.send(FLIGHT + path, body, FLY);
  }

  @NotNull
  private MockHttpServletResponse tick(@NotNull JsonNode flight, int index, @NotNull String actual)
      throws Exception {
    JsonNode job = flight.path("loadingJobs").get(index);
    return send(
        "/loading-jobs/" + job.path("id").asString(),
        "{\"ticked\":true,\"version\":%d%s}".formatted(job.path("version").asLong(), actual));
  }

  @NotNull
  private String marks(@NotNull JsonNode flight, int remaining) {
    return """
    {"flightId":"%s","routeCounter":%d,"marks":[{"terminal":{"bt":"%s"},\
    "commodity":{"bt":"%s"},"side":"SALE","remainingScu":%d}]}\
    """
        .formatted(
            flight.path("id").asString(),
            flight.path("routeCounter").asLong(),
            market.c,
            market.ore,
            remaining);
  }

  @NotNull
  private static String start(@NotNull String job) {
    return start(UUID.randomUUID(), job);
  }

  @NotNull
  private static String start(@NotNull UUID startId, @NotNull String job) {
    return "{\"startId\":\"%s\",\"jobId\":\"%s\",\"routeIndex\":0}".formatted(startId, job);
  }

  @NotNull
  private static String step(@NotNull String flight, int from, int to, int counter) {
    return "{\"flightId\":\"%s\",\"fromStep\":%d,\"toStep\":%d,\"stepCounter\":%d}"
        .formatted(flight, from, to, counter);
  }

  @NotNull
  private static String counter(@NotNull JsonNode flight) {
    return "{\"flightId\":\"%s\",\"routeCounter\":%d}"
        .formatted(flight.path("id").asString(), flight.path("routeCounter").asLong());
  }
}
