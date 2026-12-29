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
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertNamesFlownDrives;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertRefused;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.frozenShips;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarRequest;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarShips;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.sharing.internal.SharingProperties;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteSummary;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/** Saved and shared trade routes opened by an exchange client (REQ-TXCH-014). */
@SpringBootTest
class ExchangeTradeRouteOpeningTest {

  private static final String OPEN_SAVED = "/jobs/open-saved";
  private static final String OPEN_SHARED = "/jobs/open-shared";
  private static final String BOTH = PLAN + "," + READ;
  private static final String LONG_AGO = "2954-01-01T00:00:00Z";

  @Autowired private WebApplicationContext context;
  @Autowired private RouteJobs jobs;
  @Autowired private SavedRouteService savedRoutes;
  @Autowired private SharedRouteService sharedRoutes;
  @Autowired private SharingProperties sharing;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final TradeRoute found = new RandomRoutes().route();
  private ExchangeTradeRouteWorld world;
  private UUID sharer;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void anOpenedSavedRouteIsAJobWithItsDeviations_andCountsAsOpened() throws Exception {
    UUID id = saved(JobsForSaving.ended(jobs, owner(), found));

    MockHttpServletResponse opened = world.send(OPEN_SAVED, savedBody(id, ""), BOTH);

    JsonNode job = assertAnswers(opened, 202);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-job.schema.json", opened.getContentAsString(), "the opened route");
    assertThat(job.path("kind").asString()).isEqualTo("REPLAN");
    JsonNode result =
        assertAnswers(world.read("/jobs/" + job.path("id").asString(), PLAN), 200).path("result");
    assertThat(result.at("/deviations/computable").asBoolean()).isFalse();
    assertThat(result.path("refusal").asString()).isEqualTo("TRADE_ROUTE_UNKNOWN_REFERENCE");
    assertThat(result.path("unknownReferenceBt").asString(""))
        .isEqualTo(String.valueOf(JobsForSaving.REQUEST.ships().getFirst().shipTypeId()));
    assertThat(result.at("/deviations/stops/0/obstacle").asString()).isEqualTo("TERMINAL_GONE");
    assertThat(result.at("/routes/0/stops").size()).isEqualTo(found.stops().size());
    assertThat(row(id).get("last_opened_at").toString()).doesNotStartWith("2954");
  }

  @Test
  void openingASavedRouteNeedsTheReadScopeToo() throws Exception {
    UUID id = saved(JobsForSaving.ended(jobs, owner(), found));

    assertRefused(world.send(OPEN_SAVED, savedBody(id, ""), PLAN), 403, "SCOPE_MISSING");

    assertThat(row(id).get("last_opened_at").toString()).startsWith("2954");
  }

  @Test
  void aForeignAndAnUnknownSavedRouteAnswerAlike() throws Exception {
    JobOwner stranger = new JobOwner(world.member(Roles.KRT_MEMBER), RouteJobChannel.WEB);
    UUID foreign =
        savedRoutes
            .save(
                stranger,
                new SavedRouteCreateRequest(
                    JobsForSaving.ended(jobs, stranger, found), "Theirs", null, null))
            .id();

    for (UUID id : List.of(foreign, UUID.randomUUID())) {
      assertRefused(world.send(OPEN_SAVED, savedBody(id, ""), BOTH), 404, "TRADE_ROUTE_NOT_FOUND");
    }
  }

  @Test
  void aRouteCountingAStoredLoadoutOpensOnlyWithTheLoadoutScope_evenWithOtherShips()
      throws Exception {
    RouteJobShip outfitted =
        new RouteJobShip(
            UUID.randomUUID(),
            UUID.randomUUID(),
            64,
            new RouteShipValues(64, List.of(), false, null),
            new RouteJobLoadout(UUID.randomUUID(), false, List.of()));
    UUID id =
        saved(JobsForSaving.ended(jobs, owner(), found, JobsForSaving.REQUEST, List.of(outfitted)));

    for (String ships : List.of("", ships(world.shipType(96)))) {
      for (String missing : List.of(HANGAR, LOADOUTS)) {
        assertRefused(
            world.send(OPEN_SAVED, savedBody(id, ships), BOTH + "," + missing),
            403,
            "SCOPE_MISSING");
      }
    }
    assertThat(row(id).get("last_opened_at").toString()).startsWith("2954");

    for (String ships : List.of("", ships(world.shipType(96)))) {
      assertAnswers(
          world.send(OPEN_SAVED, savedBody(id, ships), BOTH + "," + HANGAR + "," + LOADOUTS), 202);
    }
  }

  @Test
  void aSavedRouteWithAHangarShipOpensOnlyWithTheHangarScope() throws Exception {
    RouteRequest request = hangarRequest();
    UUID id = saved(JobsForSaving.ended(jobs, owner(), found, request, hangarShips(request)));

    String others = ships(world.shipType(96));

    for (String ships : List.of("", others)) {
      assertRefused(world.send(OPEN_SAVED, savedBody(id, ships), BOTH), 403, "SCOPE_MISSING");
    }
    assertThat(row(id).get("last_opened_at").toString()).startsWith("2954");

    for (String ships : List.of("", others)) {
      assertAnswers(world.send(OPEN_SAVED, savedBody(id, ships), BOTH + "," + HANGAR), 202);
    }
  }

  @Test
  void otherShipsComputeTheRouteAndLeaveItsContentAlone() throws Exception {
    UUID hauler = world.shipType(192);
    UUID id = saved(JobsForSaving.ended(jobs, owner(), found));
    Map<String, Object> before = row(id);

    JsonNode job = assertAnswers(world.send(OPEN_SAVED, savedBody(id, ships(hauler)), BOTH), 202);

    assertThat(job.path("ships").size()).isEqualTo(1);
    assertThat(job.at("/ships/0/shipTypeBt").asString()).isEqualTo(hauler.toString());
    assertThat(job.at("/ships/0/plannedScu").asInt()).isEqualTo(192);
    Map<String, Object> after = row(id);
    assertThat(after.get("last_opened_at")).isNotEqualTo(before.get("last_opened_at"));
    after.keySet().removeAll(List.of("last_opened_at", "updated_at", "version"));
    before.keySet().removeAll(List.of("last_opened_at", "updated_at", "version"));
    assertThat(after).usingRecursiveComparison().isEqualTo(before);
  }

  @Test
  void aShipListIsCheckedAsInASearch() throws Exception {
    UUID id = saved(JobsForSaving.ended(jobs, owner(), found));

    JsonNode unknown =
        assertRefused(
            world.send(
                OPEN_SAVED,
                savedBody(id, ",\"ships\":[{\"shipType\":{\"uexId\":2000000001}}]"),
                BOTH),
            400,
            "TRADE_ROUTE_UNKNOWN_REFERENCE");
    assertThat(unknown.path("pointer").asString()).isEqualTo("/ships/0/shipType");
    assertRefused(
        world.send(
            OPEN_SAVED,
            savedBody(id, ",\"ships\":[{\"hangarShip\":\"" + UUID.randomUUID() + "\"}]"),
            BOTH),
        403,
        "SCOPE_MISSING");
    assertThat(
            world.send(OPEN_SAVED, savedBody(id, ships(world.shipType(96), 11)), BOTH).getStatus())
        .isEqualTo(400);
    assertThat(world.send(OPEN_SAVED, savedBody(id, ",\"ships\":[]"), BOTH).getStatus())
        .isEqualTo(400);
  }

  @Test
  void aSharedRouteOpensByItsCodeAndStoresNothing() throws Exception {
    SharedRouteSummary shared = shared();
    Map<String, Object> before = sharedRow(shared.id());

    MockHttpServletResponse opened =
        world.send(OPEN_SHARED, sharedBody(shared.code().toLowerCase(Locale.ROOT)), PLAN);

    JsonNode job = assertAnswers(opened, 202);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-job.schema.json", opened.getContentAsString(), "the opened route");
    assertThat(opened.getContentAsString()).doesNotContain(shared.code(), "Shared run");
    assertThat(job.path("kind").asString()).isEqualTo("REPLAN");
    assertThat(sharedRow(shared.id())).usingRecursiveComparison().isEqualTo(before);
    assertThat(assertAnswers(world.read("/saved-routes", READ), 200).path("items").size()).isZero();
  }

  @Test
  void aRoutesCodeTellsItsKindAlone_withEitherScopeThatOpensCodes() throws Exception {
    String code = shared().code();

    for (String scopes : List.of(PLAN, LOADOUTS, PLAN + "," + LOADOUTS)) {
      MockHttpServletResponse opened =
          world.perform(
              post("/api/v1/exchange/share-codes/open")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(sharedBody(code)),
              world.member(),
              world.client(),
              scopes);

      assertAnswers(opened, 200);
      assertThat(opened.getContentAsString()).isEqualTo("{\"kind\":\"ROUTE\"}");
    }
  }

  @Test
  void theShipsOfASharedRouteKeepTheirOwnValues_andTheAnswersSaySo() throws Exception {
    UUID drive = UUID.randomUUID();
    RouteJobShip crafted =
        new RouteJobShip(
            UUID.randomUUID(),
            null,
            120,
            new RouteShipValues(
                120,
                List.of(),
                false,
                new RouteShipDrive(
                    drive, DriveSource.LOADOUT, true, Set.of(), TestDrives.BEACON, null)),
            null);
    String code = shared(JobsForSaving.REQUEST, List.of(crafted)).code();

    MockHttpServletResponse opened = world.send(OPEN_SHARED, sharedBody(code), PLAN);

    JsonNode job = assertAnswers(opened, 202);
    ExchangePublishedSchemas.assertMatches(
        "trade-route-job.schema.json", opened.getContentAsString(), "the opened route");
    assertThat(job.path("frozenShipValues").asBoolean()).isTrue();
    assertThat(job.at("/request/ships/0/quantumDrive/bt").asString()).isEqualTo(drive.toString());

    String kept =
        assertAnswers(
                world.send(
                    "/saved-routes",
                    "{\"jobId\":\"%s\",\"routeIndex\":0,\"name\":\"Kept\"}"
                        .formatted(job.path("id").asString()),
                    WRITE),
                201)
            .path("id")
            .asString();
    MockHttpServletResponse saved = world.read("/saved-routes/" + kept, READ);
    JsonNode route = assertAnswers(saved, 200);
    ExchangePublishedSchemas.assertMatches(
        "saved-trade-route.schema.json", saved.getContentAsString(), "the kept route");
    assertThat(route.path("frozenShipValues").asBoolean()).isTrue();
    assertThat(route.at("/request/ships/0/quantumDrive/bt").asString()).isEqualTo(drive.toString());

    JsonNode plain =
        assertAnswers(
            world.send(
                "/jobs/search",
                "{\"ships\":[{\"shipType\":{\"bt\":\"%s\"}}]}".formatted(world.shipType(96)),
                PLAN),
            202);
    assertThat(plain.path("frozenShipValues").isBoolean()).isTrue();
    assertThat(plain.path("frozenShipValues").asBoolean()).isFalse();
  }

  @Test
  void aSavedRouteAndItsJobNameTheDriveAShipFliesWith_theChosenOneFirst() throws Exception {
    UUID own = UUID.randomUUID();
    UUID chosen = UUID.randomUUID();
    RouteRequest request =
        JobsForSaving.REQUEST.withShips(frozenShips(world.shipType(100), own, chosen));
    List<RouteJobShip> ships =
        Collections.nCopies(request.ships().size(), JobsForSaving.SHIPS.getFirst());
    UUID id = saved(JobsForSaving.ended(jobs, owner(), found, request, ships));

    JsonNode route = assertAnswers(world.read("/saved-routes/" + id, READ), 200);
    JsonNode job = assertAnswers(world.send(OPEN_SAVED, savedBody(id, ""), BOTH), 202);

    assertNamesFlownDrives(route, own, chosen);
    assertNamesFlownDrives(job, own, chosen);
  }

  @Test
  void aShareCodeTellsNoStartingCapital_andTheMembersOwnRouteKeepsIt() throws Exception {
    String capital = "8765432";
    RouteRequest limited =
        JobsForSaving.REQUEST.withShips(
            List.of(
                new RouteShipEntry(
                    world.shipType(96), null, null, null, 0, Long.valueOf(capital), null, null)));

    MockHttpServletResponse opened =
        world.send(OPEN_SHARED, sharedBody(shared(limited, JobsForSaving.SHIPS).code()), PLAN);

    String id = assertAnswers(opened, 202).path("id").asString();
    MockHttpServletResponse read = world.read("/jobs/" + id, PLAN);
    assertAnswers(read, 200);
    String kept =
        assertAnswers(
                world.send(
                    "/saved-routes",
                    "{\"jobId\":\"%s\",\"routeIndex\":0,\"name\":\"Kept\"}".formatted(id),
                    WRITE),
                201)
            .path("id")
            .asString();
    MockHttpServletResponse copy = world.read("/saved-routes/" + kept, READ);
    assertAnswers(copy, 200);
    assertThat(opened.getContentAsString() + read.getContentAsString() + copy.getContentAsString())
        .doesNotContain(capital);

    UUID own = saved(JobsForSaving.ended(jobs, owner(), found, limited, JobsForSaving.SHIPS));
    assertThat(
            assertAnswers(world.read("/saved-routes/" + own, READ), 200)
                .at("/request/ships/0/startingCapital")
                .asString())
        .isEqualTo(capital);
  }

  @Test
  void anUnknownAndARevokedCodeAnswerAlike_andLookupsHaveABudget() throws Exception {
    SharedRouteSummary shared = shared();
    sharedRoutes.revoke(sharer, shared.id());

    assertRefused(
        world.send(OPEN_SHARED, sharedBody(shared.code()), PLAN),
        404,
        "TRADE_ROUTE_SHARE_NOT_FOUND");
    for (int lookup = 1; lookup < sharing.lookupBudget().capacity(); lookup++) {
      assertRefused(
          world.send(OPEN_SHARED, sharedBody("no such code"), PLAN),
          404,
          "TRADE_ROUTE_SHARE_NOT_FOUND");
    }
    MockHttpServletResponse limited = world.send(OPEN_SHARED, sharedBody("no such code"), PLAN);
    assertRefused(limited, 429, "RATE_LIMIT_EXCEEDED");
    assertThat(limited.getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();
  }

  @Test
  void theWebAndTheExchangeSpendOneBudgetOfLookups() throws Exception {
    String code = shared().code();
    for (int lookup = 0; lookup < sharing.lookupBudget().capacity(); lookup++) {
      if (lookup % 2 == 0) {
        assertAnswers(world.lookUpInTheWeb(code), 200);
      } else {
        assertRefused(
            world.send(OPEN_SHARED, sharedBody("no such code"), PLAN),
            404,
            "TRADE_ROUTE_SHARE_NOT_FOUND");
      }
    }

    assertRefused(world.send(OPEN_SHARED, sharedBody(code), PLAN), 429, "RATE_LIMIT_EXCEEDED");
    assertAnswers(world.lookUpInTheWeb(code), 429);
  }

  @NotNull
  private SharedRouteSummary shared() {
    return shared(
        JobsForSaving.REQUEST,
        List.of(
            new RouteJobShip(
                UUID.randomUUID(),
                null,
                96,
                new RouteShipValues(96, List.of(), false, null),
                null)));
  }

  @NotNull
  private SharedRouteSummary shared(
      @NotNull RouteRequest request, @NotNull List<RouteJobShip> ships) {
    sharer = world.member(Roles.KRT_MEMBER);
    JobOwner owner = new JobOwner(sharer, RouteJobChannel.WEB);
    return sharedRoutes.share(
        owner,
        new SharedRouteCreateRequest(
            JobsForSaving.ended(jobs, owner, found, request, ships), null, "Shared run", null));
  }

  @NotNull
  private JobOwner owner() {
    return new JobOwner(world.member(), RouteJobChannel.WEB);
  }

  @NotNull
  private UUID saved(@NotNull RouteBase source) {
    UUID id =
        savedRoutes.save(owner(), new SavedRouteCreateRequest(source, "Iron run", null, null)).id();
    jdbc.update(
        "UPDATE trade_route_saved SET last_opened_at = '" + LONG_AGO + "' WHERE id = ?", id);
    return id;
  }

  @NotNull
  private Map<String, Object> row(@NotNull UUID id) {
    return jdbc.queryForMap("SELECT * FROM trade_route_saved WHERE id = ?", id);
  }

  @NotNull
  private Map<String, Object> sharedRow(@NotNull UUID id) {
    return jdbc.queryForMap("SELECT * FROM trade_route_shared WHERE id = ?", id);
  }

  @NotNull
  private static String ships(@NotNull UUID type) {
    return ships(type, 1);
  }

  @NotNull
  private static String ships(@NotNull UUID type, int count) {
    return ",\"ships\":[{\"shipType\":{\"bt\":\"%s\"},\"count\":%d}]".formatted(type, count);
  }

  @NotNull
  private static String savedBody(@NotNull UUID id, @NotNull String more) {
    return "{\"savedRouteId\":\"%s\"%s}".formatted(id, more);
  }

  @NotNull
  private static String sharedBody(@NotNull String code) {
    return "{\"code\":\"" + code + "\"}";
  }
}
