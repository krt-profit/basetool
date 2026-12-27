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
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertRefused;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.FittedDrives;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The loadouts a client plans a trade route with (REQ-LXCH-010, REQ-TXCH-012, REQ-TXCH-013). */
@SpringBootTest
class ExchangeTradeRouteLoadoutsTest {

  private static final String JOB_SCHEMA = "trade-route-job.schema.json";
  private static final String SEARCH = "/jobs/search";
  private static final String WITHOUT = PLAN + "," + HANGAR;
  private static final String FAMILY =
      String.join(",", PLAN, READ, WRITE, ExchangeCapability.TRADE_ROUTES_FLY.getScope());
  private static final String REFUSED = "403 SCOPE_MISSING ";
  private static final String WITH = WITHOUT + "," + LOADOUTS;
  private static final String ACTIVE = "{\"kind\":\"ACTIVE\"}";
  private static final String DEFAULT = "{\"kind\":\"DEFAULT\"}";

  @Autowired private WebApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;
  private FittedDrives drives;
  private UUID shipType;
  private UUID ship;
  private UUID activeDrive;
  private UUID storedDrive;
  private UUID active;
  private UUID stored;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
    drives = new FittedDrives(context, committed);
    shipType = world.shipType(96);
    drives.slotIn(shipType);
    ship = ship(world.member());
    activeDrive = drives.drive("Active drive " + UUID.randomUUID(), TestDrives.TS_2);
    storedDrive = drives.drive("Stored drive " + UUID.randomUUID(), TestDrives.BEACON);
    drives.fit(ship, activeDrive);
    active =
        jdbc.queryForObject(
            "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, ship);
    stored = drives.stored(ship, storedDrive);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void withTheScopeTheChosenLoadoutCounts_andTheActiveOneWithoutAChoice() throws Exception {
    JsonNode preset = started(ship, null, WITH);
    JsonNode named = started(ship, ACTIVE, WITH);
    JsonNode chosen = started(ship, stored(stored), WITH);
    JsonNode factory = started(ship, DEFAULT, WITH);

    for (JsonNode job : List.of(preset, named)) {
      assertThat(job.at("/request/ships/0/loadout").toString()).isEqualTo(ACTIVE);
      assertCounts(job, activeDrive, active);
    }
    assertThat(chosen.at("/request/ships/0/loadout/loadoutId").asString())
        .isEqualTo(stored.toString());
    assertCounts(chosen, storedDrive, stored);
    assertThat(factory.at("/request/ships/0/loadout").toString()).isEqualTo(DEFAULT);
    assertDefault(factory);
  }

  @Test
  void withoutTheScopeAShipWithAndOneWithoutALoadoutAnswerAlike() throws Exception {
    UUID plain = ship(world.member());

    for (String loadout : new String[] {null, DEFAULT}) {
      JsonNode outfitted = started(ship, loadout, WITHOUT);

      assertDefault(outfitted);
      assertThat(comparable(outfitted, ship))
          .isEqualTo(comparable(started(plain, loadout, WITHOUT), plain));
    }
  }

  @Test
  void withoutTheScopeNoOtherLoadoutCanBeNamed_whetherItExistsOrNot() throws Exception {
    for (String loadout : List.of(ACTIVE, stored(stored), stored(UUID.randomUUID()))) {
      assertRefused(search(ship, loadout, WITHOUT), 403, "SCOPE_MISSING");
    }
  }

  @Test
  void aMissingLoadoutAndOneOfAnotherMemberCountAsGone() throws Exception {
    UUID foreign = drives.stored(ship(world.member(Roles.KRT_MEMBER)), storedDrive);

    for (UUID loadout : List.of(foreign, UUID.randomUUID())) {
      JsonNode job = started(ship, stored(loadout), WITH);

      assertThat(job.at("/ships/0/loadout/chosenGone").asBoolean()).isTrue();
      assertThat(job.at("/ships/0/loadout/loadoutId").asString()).isEqualTo(active.toString());
      assertThat(job.at("/ships/0/quantumDriveBt").asString()).isEqualTo(activeDrive.toString());
    }
  }

  @Test
  void aLoadoutOfAnotherOwnShipIsRefusedWhereTheClientNamesIt() throws Exception {
    UUID ofTheOther = drives.stored(ship(world.member()), storedDrive);

    JsonNode problem =
        assertRefused(search(ship, stored(ofTheOther), WITH), 400, "TRADE_ROUTE_UNKNOWN_REFERENCE");

    assertThat(problem.path("pointer").asString()).isEqualTo("/ships/0/loadout/loadoutId");
    assertThat(problem.toString()).doesNotContain(ofTheOther.toString());
  }

  @Test
  void anIdGoesWithAStoredChoiceOnly() throws Exception {
    for (String loadout :
        List.of(
            "{\"kind\":\"STORED\"}",
            "{\"kind\":\"ACTIVE\",\"loadoutId\":\"%s\"}".formatted(stored))) {
      assertRefused(search(ship, loadout, WITH), 400, "CONSTRAINT_VIOLATION");
    }
  }

  @Test
  void aSlotWhereTheFactoryPartStandsInIsNamed() throws Exception {
    UUID other = ship(world.member());
    drives.fit(other, null);

    JsonNode job = started(other, null, WITH);

    JsonNode standIn = job.at("/ships/0/loadout/standIns/0");
    assertThat(standIn.path("slot").asString()).isNotBlank();
    assertThat(standIn.path("slotKind").asString()).isEqualTo("QUANTUM_DRIVE");
    assertThat(standIn.path("reason").asString()).isEqualTo("EMPTY_DRIVE_SLOT");
  }

  @Test
  void aJobWhoseChosenLoadoutIsGoneClosesWithTheScope() throws Exception {
    UUID plain = ship(world.member());
    String gone = "/jobs/" + started(plain, stored(UUID.randomUUID()), WITH).path("id").asString();

    assertRefused(world.read(gone, WITHOUT), 403, "SCOPE_MISSING");

    JsonNode job = assertAnswers(world.read(gone, WITH), 200);
    assertThat(job.at("/ships/0/loadout/chosenGone").asBoolean()).isTrue();
    assertThat(job.at("/ships/0/loadout").has("loadoutId")).isFalse();
    assertThat(job.path("defaultLoadouts").asBoolean()).isTrue();
  }

  @Test
  void withoutTheScopeAChoiceThatIsGoneAnswersLikeOneThatExists() throws Exception {
    String scopes = FAMILY + "," + HANGAR;
    String existing = started(ship, stored(stored), WITH).path("id").asString();
    String gone = started(ship, stored(UUID.randomUUID()), WITH).path("id").asString();

    Map<String, String> refusals = answers(existing, scopes);

    assertThat(refusals.values()).allMatch(answer -> answer.startsWith(REFUSED));
    assertThat(answers(gone, scopes)).isEqualTo(refusals);
    assertThat(answers(routeJob(stored(stored)), scopes)).isEqualTo(refusals);
  }

  @Test
  void withoutTheHangarScopeAJobWithoutARouteAnswersLikeOneWithARoute() throws Exception {
    String scopes = FAMILY + "," + LOADOUTS;

    Map<String, String> refusals = answers(routeJob(DEFAULT), scopes);

    assertThat(refusals.values()).allMatch(answer -> answer.startsWith(REFUSED));
    assertThat(answers(started(ship, DEFAULT, WITH).path("id").asString(), scopes))
        .isEqualTo(refusals);
  }

  @Test
  void aStepKeepsTheChoiceOfItsBase_andTheDefaultOneWithoutTheScope() throws Exception {
    String base = routeJob(stored(stored));
    String step =
        "{\"base\":{\"jobId\":\"%s\",\"routeIndex\":0},\"mode\":\"KEEP\"}".formatted(base);

    assertCounts(assertAnswers(world.send("/jobs/replan", step, WITH), 202), storedDrive, stored);
    assertRefused(world.send("/jobs/replan", step, WITHOUT), 403, "SCOPE_MISSING");
  }

  @NotNull
  private UUID ship(@NotNull UUID owner) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, version, ship_type_id, insurance, fitted, owner_id, origin)"
            + " VALUES (?, 0, ?, 'LTI', FALSE, ?, 'PLEDGE')",
        id,
        shipType,
        owner);
    return id;
  }

  @NotNull
  private static String stored(@NotNull UUID loadout) {
    return "{\"kind\":\"STORED\",\"loadoutId\":\"%s\"}".formatted(loadout);
  }

  @NotNull
  private static String entry(@NotNull UUID ship, String loadout) {
    return "{\"hangarShip\":\"%s\"%s}"
        .formatted(ship, loadout == null ? "" : ",\"loadout\":" + loadout);
  }

  @NotNull
  private MockHttpServletResponse search(
      @NotNull UUID hangarShip, String loadout, @NotNull String scopes) throws Exception {
    return world.send(SEARCH, "{\"ships\":[%s]}".formatted(entry(hangarShip, loadout)), scopes);
  }

  @NotNull
  private JsonNode started(@NotNull UUID hangarShip, String loadout, @NotNull String scopes)
      throws Exception {
    MockHttpServletResponse started = search(hangarShip, loadout, scopes);
    JsonNode job = assertAnswers(started, 202);
    ExchangePublishedSchemas.assertMatches(JOB_SCHEMA, started.getContentAsString(), "the start");
    return job;
  }

  /** Computes a route over two stops with the ship and waits for it. */
  @NotNull
  private String routeJob(@NotNull String loadout) throws Exception {
    CommittedTradeMarket market = new CommittedTradeMarket(context, committed);
    String job =
        assertAnswers(
                world.send(
                    "/jobs/replan",
                    "{\"mode\":\"REPLAN\",\"request\":{\"ships\":[%s]},\"stops\":[%s,%s]}"
                        .formatted(
                            entry(ship, loadout),
                            "{\"terminal\":{\"bt\":\"" + market.a + "\"}}",
                            "{\"terminal\":{\"bt\":\"" + market.c + "\"}}"),
                    WITH),
                202)
            .path("id")
            .asString();
    awaitRoute(job);
    return job;
  }

  /** Names a job in every operation that takes one and keeps what each answers. */
  @NotNull
  private Map<String, String> answers(@NotNull String job, @NotNull String scopes)
      throws Exception {
    String route = "\"jobId\":\"%s\",\"routeIndex\":0".formatted(job);
    Map<String, MockHttpServletResponse> responses =
        Map.of(
            "read",
            world.read("/jobs/" + job, scopes),
            "stop",
            world.send("/jobs/" + job + "/stop", "", scopes),
            "replan",
            world.send("/jobs/replan", "{\"base\":{" + route + "},\"mode\":\"KEEP\"}", scopes),
            "save",
            world.send("/saved-routes", "{" + route + ",\"name\":\"Copy\"}", scopes),
            "fly",
            world.send(
                "/flight", "{\"startId\":\"" + UUID.randomUUID() + "\"," + route + "}", scopes));
    Map<String, String> answers = new TreeMap<>();
    for (Map.Entry<String, MockHttpServletResponse> response : responses.entrySet()) {
      ObjectNode body = (ObjectNode) json(response.getValue());
      body.remove("correlationId");
      answers.put(
          response.getKey(),
          response.getValue().getStatus()
              + " "
              + body.path("code").asString()
              + " "
              + body.toString().replace(job, "job"));
    }
    return answers;
  }

  private void awaitRoute(@NotNull String job) {
    await()
        .pollInSameThread()
        .until(
            () -> assertAnswers(world.read("/jobs/" + job, WITH), 200),
            read -> read.at("/result/routes/0").isObject() && !read.path("endedAt").isNull());
  }

  private static void assertCounts(
      @NotNull JsonNode job, @NotNull UUID drive, @NotNull UUID loadout) {
    assertThat(job.at("/ships/0/quantumDriveBt").asString()).isEqualTo(drive.toString());
    assertThat(job.at("/ships/0/loadout/loadoutId").asString()).isEqualTo(loadout.toString());
    assertThat(job.at("/ships/0/loadout/chosenGone").asBoolean(true)).isFalse();
    assertThat(job.at("/ships/0/loadout/craftedDrive").asBoolean(true)).isFalse();
    assertThat(job.path("defaultLoadouts").asBoolean(true)).isFalse();
  }

  private static void assertDefault(@NotNull JsonNode job) {
    assertThat(job.at("/request/ships/0/loadout").toString()).isEqualTo(DEFAULT);
    assertThat(job.at("/ships/0").has("loadout")).isFalse();
    assertThat(job.path("defaultLoadouts").asBoolean()).isTrue();
  }

  /** Leaves out what differs between two jobs of any two ships. */
  @NotNull
  private static String comparable(@NotNull JsonNode job, @NotNull UUID hangarShip) {
    ObjectNode copy = (ObjectNode) job.deepCopy();
    copy.remove(List.of("id", "createdAt", "startedAt", "endedAt", "status", "ahead", "result"));
    copy.remove("improvements");
    return copy.toString().replace(hangarShip.toString(), "ship");
  }
}
