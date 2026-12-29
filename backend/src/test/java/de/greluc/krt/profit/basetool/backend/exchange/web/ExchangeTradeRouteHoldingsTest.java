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
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.LOADOUTS;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.PLAN;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.READ;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.WRITE;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertAnswers;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarRequest;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarShips;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.testsupport.exchange.ExchangeSeam;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/**
 * No route of the family hands out, uses or changes a job, saved route or flight whose ships or
 * loadouts the client may not read (REQ-TXCH-002, REQ-LXCH-010). A new operation has to be sorted
 * in here.
 */
@SpringBootTest
class ExchangeTradeRouteHoldingsTest {

  private static final String FLY = ExchangeCapability.TRADE_ROUTES_FLY.getScope();
  private static final String FAMILY_SCOPES = String.join(",", PLAN, READ, WRITE, FLY);
  private static final String WITHOUT_HANGAR = FAMILY_SCOPES + "," + LOADOUTS;
  private static final String WITHOUT_LOADOUTS = FAMILY_SCOPES + "," + HANGAR;
  private static final String EVERY_SCOPE = WITHOUT_HANGAR + "," + HANGAR;
  private static final String FAMILY = "/trade-routes";
  private static final String REFUSED = "403 SCOPE_MISSING";

  /** The operations that name nothing the Basetool holds of the member's routes. */
  private static final Set<String> FREE =
      Set.of(
          "GET /catalog",
          "GET /settings",
          "POST /jobs/search",
          "POST /jobs/open-shared",
          "GET /stop-ratings",
          "GET /stop-ratings/mine",
          "POST /stop-ratings/reports",
          "POST /stop-ratings/reports/{id}/delete");

  /** The lists, which show an entry the client may not read without its figures. */
  private static final Set<String> LISTS = Set.of("GET /saved-routes", "GET /flight/history");

  /** The edit steps with what each needs beside its base. */
  private static final Map<String, String> STEPS =
      Map.of(
          "replan",
          "",
          "optimise",
          "",
          "candidates",
          ",\"position\":1",
          "alternatives",
          ",\"stop\":0");

  @Autowired private WebApplicationContext context;
  @Autowired private RouteJobs jobs;
  @Autowired private RouteEdits edits;
  @Autowired private SavedRouteService savedRoutes;
  @Autowired private FlightStarting starting;
  @Autowired private FlightEnding ending;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final RandomRoutes made = new RandomRoutes();
  private ExchangeTradeRouteWorld world;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @ParameterizedTest
  @EnumSource
  void whatTheClientMayNotReadIsClosedToEveryOperation(Closed closed) throws Exception {
    Map<String, List<Call>> calls = calls(held(closed));
    Map<String, Object> before = stored();
    Map<String, String> answers = new TreeMap<>();

    for (Map.Entry<String, List<Call>> operation : calls.entrySet()) {
      for (Call call : operation.getValue()) {
        String answer = answer(send(operation.getKey(), call, closed.scopes));
        if (!answer.equals(REFUSED)) {
          answers.put(operation.getKey() + " " + call, answer);
        }
      }
    }

    assertThat(answers).isEmpty();
    assertThat(stored()).isEqualTo(before);
  }

  @ParameterizedTest
  @EnumSource
  void aListShowsItWithoutItsFigures(Closed closed) throws Exception {
    held(closed);

    for (String list : List.of("/saved-routes", "/flight/history")) {
      JsonNode item = assertAnswers(world.read(list, closed.scopes), 200).at("/items/0");
      assertThat(item.path("figuresWithheld").asBoolean()).as(list).isTrue();
      for (String figure : List.of("profit", "duration", "profitPerHour", "earned", "planned")) {
        assertThat(item.path(figure).isNull() || item.path(figure).isMissingNode())
            .as(list + " " + figure)
            .isTrue();
      }
    }
  }

  @ParameterizedTest
  @EnumSource
  void theMissingScopeOpensIt(Closed closed) throws Exception {
    Held held = held(closed);

    assertAnswers(world.read("/jobs/" + held.source().jobId(), EVERY_SCOPE), 200);
    assertAnswers(world.read("/saved-routes/" + held.savedRoute(), EVERY_SCOPE), 200);
    assertAnswers(world.read("/flight", EVERY_SCOPE), 200);
    for (String list : List.of("/saved-routes", "/flight/history")) {
      assertThat(
              assertAnswers(world.read(list, EVERY_SCOPE), 200)
                  .at("/items/0/figuresWithheld")
                  .asBoolean())
          .as(list)
          .isFalse();
    }
  }

  @Test
  void aJobComputedWithOtherShipsStaysClosedWithTheHangarShipItIsComparedWith() throws Exception {
    Held held = held(Closed.HANGAR_SHIP);
    String body =
        "{\"savedRouteId\":\"%s\",\"ships\":[{\"shipType\":{\"bt\":\"%s\"}}]}"
            .formatted(held.savedRoute(), held.shipType());
    String job =
        "/jobs/"
            + assertAnswers(world.send("/jobs/open-saved", body, EVERY_SCOPE), 202)
                .path("id")
                .asString();

    for (String path : List.of(job + "/stop", job)) {
      MockHttpServletResponse refused =
          path.endsWith("/stop")
              ? world.send(path, "", WITHOUT_HANGAR)
              : world.read(path, WITHOUT_HANGAR);
      assertThat(answer(refused)).as(path).isEqualTo(REFUSED);
    }
    assertAnswers(world.read(job, EVERY_SCOPE), 200);
  }

  @Test
  void aFlightTellsNothingOfTheHangarShipItsRouteWasEditedFrom() throws Exception {
    CommittedTradeMarket market = new CommittedTradeMarket(context, committed);
    JobOwner web = new JobOwner(world.member(), RouteJobChannel.WEB);
    RouteJob withHangarShip =
        replanned(
            web,
            new RouteEdit(
                null,
                shipped(new RouteShipEntry(null, null, hangarShip(), null, 0, null, null, null)),
                List.of(new RouteEditStop(market.a, null), new RouteEditStop(market.c, null)),
                null,
                null),
            RouteCargoMode.REPLAN);
    RouteJob asType =
        replanned(
            web,
            new RouteEdit(
                new RouteBase(withHangarShip.id(), 0),
                shipped(
                    new RouteShipEntry(world.shipType(40), null, null, null, 0, null, null, null)),
                null,
                null,
                null),
            RouteCargoMode.KEEP);
    MemberFlight flight = flown(web, new RouteBase(asType.id(), 0));
    assertThat(comparisonsStored()).isZero();

    String body =
        "{\"base\":{\"flightId\":\"%s\",\"routeCounter\":%d},\"mode\":\"KEEP\"}"
            .formatted(flight.id(), flight.routeCounter());
    String job =
        "/jobs/"
            + assertAnswers(world.send("/jobs/replan", body, WITHOUT_HANGAR), 202)
                .path("id")
                .asString();
    await()
        .pollInSameThread()
        .until(() -> !assertAnswers(world.read(job, WITHOUT_HANGAR), 200).path("endedAt").isNull());

    JsonNode before =
        assertAnswers(world.read(job, WITHOUT_HANGAR), 200).at("/result/routes/0/change/before");
    assertThat(before.path("profit").asLong()).isEqualTo(2_800);
    assertThat(comparisonsStored()).isZero();
  }

  @Test
  void everyOperationOfTheFamilyIsSortedInHere() {
    Set<String> family =
        ExchangeSeam.OPERATIONS.stream()
            .filter(operation -> operation.relayPath().startsWith(FAMILY))
            .map(operation ->
                operation.method() + " " + operation.relayPath().substring(FAMILY.length()))
            .collect(Collectors.toSet());

    assertThat(family)
        .containsExactlyInAnyOrderElementsOf(
            Stream.of(FREE, LISTS, calls(held(Closed.HANGAR_SHIP)).keySet())
                .flatMap(Set::stream)
                .toList());
  }

  /** Gives the member a ship of 100 SCU. */
  @NotNull
  private UUID hangarShip() {
    HangarFixtures hangar =
        HangarFixtures.of(context).withTag("Holdings" + UUID.randomUUID()).withCommitted(committed);
    UUID ship =
        hangar
            .ship(
                hangar.member("owner"),
                hangar.shipType("Hauler", true, CommittedTradeMarket::makeHauler))
            .getId();
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", world.member(), ship);
    return ship;
  }

  @NotNull
  private static RouteRequest shipped(@NotNull RouteShipEntry ship) {
    return new RouteRequest(
        List.of(ship),
        null,
        false,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Runs an edit step to its end. */
  @NotNull
  private RouteJob replanned(
      @NotNull JobOwner owner, @NotNull RouteEdit edit, @NotNull RouteCargoMode mode) {
    UUID job = edits.replan(new RouteReplanRequest(edit, mode, null), owner, null).id();
    return await()
        .pollInSameThread()
        .until(() -> jobs.read(job, owner), read -> read.status().isEnded());
  }

  /** Counts the stored routes of the member's flight that still compare themselves with another. */
  private long comparisonsStored() {
    Long count =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM (
              SELECT route FROM trade_route_flight WHERE user_id = ?
              UNION ALL
              SELECT earlier.route FROM trade_route_flight_plan earlier
              JOIN trade_route_flight flight ON flight.id = earlier.flight_id
              WHERE flight.user_id = ?
            ) stored
            WHERE stored.route ->> 'change' IS NOT NULL
            """,
            Long.class,
            world.member(),
            world.member());
    return count == null ? 0 : count;
  }

  /** Keeps one route in every place the Basetool holds routes in. */
  @NotNull
  private Held held(@NotNull Closed closed) {
    RouteRequest request = closed.request();
    List<RouteJobShip> ships = closed.ships();
    JobOwner web = new JobOwner(world.member(), RouteJobChannel.WEB);
    JobOwner client = new JobOwner(world.member(), new RouteJobChannel(world.client()));
    RouteBase onTheWeb = JobsForSaving.ended(jobs, web, made.route(), request, ships);
    MemberFlight ended = flown(web, onTheWeb);
    UUID entry = ending.abandon(web, ended.id(), ended.routeCounter());
    UUID open =
        savedRoutes
            .save(
                web,
                new SavedRouteCreateRequest(
                    JobsForSaving.ended(jobs, web, made.route()), "Open", null, null))
            .id();
    UUID saved =
        savedRoutes.save(web, new SavedRouteCreateRequest(onTheWeb, "Closed", null, null)).id();
    jdbc.update("UPDATE trade_route_saved SET last_opened_at = '2954-01-01Z' WHERE id = ?", open);
    jdbc.update("UPDATE trade_route_saved SET last_opened_at = '2955-01-01Z' WHERE id = ?", saved);
    return new Held(
        JobsForSaving.ended(jobs, client, made.route(), request, ships),
        JobsForSaving.ended(jobs, client, made.route()),
        open,
        saved,
        flown(web, onTheWeb),
        entry,
        world.shipType(96));
  }

  @NotNull
  private MemberFlight flown(@NotNull JobOwner owner, @NotNull RouteBase source) {
    return starting.start(
        FlightWriter.of(owner),
        new FlightStartRequest(
            UUID.randomUUID(),
            source.jobId(),
            source.routeIndex(),
            FlightSourceKind.COMPUTED,
            null,
            null,
            null,
            null));
  }

  @NotNull
  private static Map<String, List<Call>> calls(@NotNull Held held) {
    String job = held.source().jobId().toString();
    String base = "\"jobId\":\"%s\",\"routeIndex\":0".formatted(job);
    String openBase = "\"jobId\":\"%s\",\"routeIndex\":0".formatted(held.openSource().jobId());
    String saved = held.savedRoute().toString();
    MemberFlight flight = held.flight();
    String counter =
        "\"flightId\":\"%s\",\"routeCounter\":%d".formatted(flight.id(), flight.routeCounter());
    String ownShips = "\"ships\":[{\"shipType\":{\"bt\":\"%s\"}}]".formatted(held.shipType());
    Map<String, List<Call>> calls = new LinkedHashMap<>();
    calls.put("GET /jobs/{id}", List.of(new Call(job, "")));
    calls.put("POST /jobs/{id}/stop", List.of(new Call(job, "")));
    calls.put(
        "POST /jobs/open-saved",
        bodies(
            "\"savedRouteId\":\"%s\"".formatted(saved),
            "\"savedRouteId\":\"%s\",%s".formatted(saved, ownShips)));
    STEPS.forEach((step, more) ->
        calls.put("POST /jobs/" + step, steps(List.of(base, counter), more, ownShips)));
    calls.put("GET /saved-routes/{id}", List.of(new Call(saved, "")));
    calls.put("POST /saved-routes", bodies(base + ",\"name\":\"Copy\""));
    calls.put(
        "POST /saved-routes/{id}/label",
        List.of(new Call(saved, "{\"name\":\"Slow\",\"labelVersion\":0}")));
    calls.put(
        "POST /saved-routes/{id}/content",
        List.of(
            new Call(saved, "{" + openBase + ",\"contentVersion\":0}"),
            new Call(held.openRoute().toString(), "{" + base + ",\"contentVersion\":0}")));
    calls.put("POST /saved-routes/{id}/delete", List.of(new Call(saved, "{\"contentVersion\":0}")));
    calls.put("GET /flight", List.of(new Call("", "")));
    calls.put("POST /flight", bodies("\"startId\":\"%s\",%s".formatted(UUID.randomUUID(), base)));
    calls.put(
        "POST /flight/position",
        bodies(
            "\"flightId\":\"%s\",\"fromStep\":0,\"toStep\":1,\"stepCounter\":%d"
                .formatted(flight.id(), flight.stepCounter())));
    calls.put(
        "POST /flight/loading-jobs/{id}",
        List.of(
            new Call(
                flight.loadingJobs().getFirst().id().toString(),
                "{\"ticked\":true,\"version\":0}")));
    calls.put("POST /flight/marks", bodies(counter + ",\"marks\":[]"));
    for (String write : List.of("undo", "redo", "finish", "abandon")) {
      calls.put("POST /flight/" + write, bodies(counter));
    }
    calls.put(
        "POST /flight/history/{id}/delete", List.of(new Call(held.endedFlight().toString(), "{}")));
    return calls;
  }

  /** Names each base alone and with a request of the client's own. */
  @NotNull
  private static List<Call> steps(
      @NotNull List<String> bases, @NotNull String more, @NotNull String ownShips) {
    List<Call> calls = new ArrayList<>();
    for (String base : bases) {
      String step = "\"base\":{" + base + "}" + more;
      calls.addAll(bodies(step, step + ",\"request\":{" + ownShips + "}"));
    }
    return calls;
  }

  @NotNull
  private static List<Call> bodies(@NotNull String... members) {
    return Stream.of(members).map(body -> new Call("", "{" + body + "}")).toList();
  }

  @NotNull
  private MockHttpServletResponse send(
      @NotNull String operation, @NotNull Call call, @NotNull String scopes) throws Exception {
    String path = operation.substring(operation.indexOf(' ') + 1).replace("{id}", call.id());
    return operation.startsWith("GET ")
        ? world.read(path, scopes)
        : world.send(path, call.body(), scopes);
  }

  @NotNull
  private static String answer(@NotNull MockHttpServletResponse response) throws Exception {
    return response.getStatus() + " " + json(response).path("code").asString("");
  }

  /** Reads everything a refused write could have changed. */
  @NotNull
  private Map<String, Object> stored() {
    return Map.of(
        "saved",
        jdbc.queryForList(
            "SELECT * FROM trade_route_saved WHERE user_id = ? ORDER BY id", world.member()),
        "flights",
        jdbc.queryForList(
            "SELECT * FROM trade_route_flight WHERE user_id = ? ORDER BY id", world.member()));
  }

  /**
   * What the Basetool holds for the member.
   *
   * @param source the client's job of the closed route
   * @param openSource the client's job of a route it may read
   * @param openRoute a saved route the client may read
   * @param savedRoute the closed route, saved and opened last
   * @param flight the closed route, flown
   * @param endedFlight the closed route in the flight history
   * @param shipType a ship type the client may name instead
   */
  private record Held(
      @NotNull RouteBase source,
      @NotNull RouteBase openSource,
      @NotNull UUID openRoute,
      @NotNull UUID savedRoute,
      @NotNull MemberFlight flight,
      @NotNull UUID endedFlight,
      @NotNull UUID shipType) {}

  /**
   * One request of an operation.
   *
   * @param id what the path names, or empty
   * @param body the body, or empty
   */
  private record Call(@NotNull String id, @NotNull String body) {}

  /** Why the client may not read the route. */
  @RequiredArgsConstructor
  private enum Closed {
    /** Its request names a hangar ship. */
    HANGAR_SHIP(WITHOUT_HANGAR),
    /** Only the ships it was computed with name one, which the member no longer has. */
    GONE_HANGAR_SHIP(WITHOUT_HANGAR),
    /** A stored loadout counts in it. */
    STORED_LOADOUT(WITHOUT_LOADOUTS),
    /** Its request names a stored loadout, which is gone and counts in nothing. */
    GONE_LOADOUT(WITHOUT_LOADOUTS);

    private static final RouteRequest HANGAR_REQUEST = hangarRequest();
    private static final UUID LOADOUT = UUID.randomUUID();
    private static final RouteRequest LOADOUT_REQUEST =
        JobsForSaving.REQUEST.withShips(
            List.of(
                new RouteShipEntry(
                    null,
                    null,
                    UUID.randomUUID(),
                    null,
                    0,
                    null,
                    new RouteShipLoadout(RouteLoadoutKind.STORED, LOADOUT),
                    null)));

    /** Every scope of the family but the one that would open it. */
    private final String scopes;

    @NotNull
    private RouteRequest request() {
      return switch (this) {
        case HANGAR_SHIP -> HANGAR_REQUEST;
        case GONE_LOADOUT -> LOADOUT_REQUEST;
        case GONE_HANGAR_SHIP, STORED_LOADOUT -> JobsForSaving.REQUEST;
      };
    }

    @NotNull
    private List<RouteJobShip> ships() {
      return switch (this) {
        case HANGAR_SHIP, GONE_HANGAR_SHIP -> hangarShips(HANGAR_REQUEST);
        case STORED_LOADOUT -> outfitted(new RouteJobLoadout(LOADOUT, false, List.of()));
        case GONE_LOADOUT -> outfitted(new RouteJobLoadout(null, true, List.of()));
      };
    }

    @NotNull
    private static List<RouteJobShip> outfitted(@NotNull RouteJobLoadout loadout) {
      return List.of(hangarShips(LOADOUT_REQUEST).getFirst().withLoadout(loadout));
    }
  }
}
