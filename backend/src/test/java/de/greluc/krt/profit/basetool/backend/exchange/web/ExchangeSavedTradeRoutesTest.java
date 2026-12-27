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
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.WRITE;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertAnswers;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertRefused;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarRequest;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.hangarShips;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.PriceSyncReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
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

/** The member's saved trade routes for an exchange client (REQ-TXCH-017). */
@SpringBootTest
class ExchangeSavedTradeRoutesTest {

  private static final String SAVED = "/saved-routes";
  private static final String BOTH = READ + "," + WRITE;
  private static final int MAX_PER_MEMBER = 50;

  @Autowired private WebApplicationContext context;
  @Autowired private RouteJobs jobs;
  @Autowired private PriceSyncReader syncs;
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

  @Test
  void aSavedRouteIsReadWithTheFiguresTheJobFound() throws Exception {
    TradeRoute found = made.route();
    JsonNode written = assertAnswers(save(job(found), "Iron run", "By night"), 201);
    String id = written.path("id").asString();

    MockHttpServletResponse list = world.read(SAVED, READ);
    MockHttpServletResponse detail = world.read(SAVED + "/" + id, READ);

    JsonNode item = assertAnswers(list, 200).at("/items/0");
    JsonNode route = assertAnswers(detail, 200);
    ExchangePublishedSchemas.assertMatches(
        "saved-trade-route-list.schema.json", list.getContentAsString(), "the list");
    ExchangePublishedSchemas.assertMatches(
        "saved-trade-route.schema.json", detail.getContentAsString(), "the route");
    long profit = found.profit().setScale(0, RoundingMode.HALF_UP).longValueExact();
    assertThat(item.path("id").asString()).isEqualTo(id);
    assertThat(item.path("name").asString()).isEqualTo("Iron run");
    assertThat(item.path("note").asString()).isEqualTo("By night");
    assertThat(item.path("figuresWithheld").asBoolean()).isFalse();
    assertThat(item.path("profit").asLong()).isEqualTo(profit);
    long cautious = found.cautious().profit().setScale(0, RoundingMode.HALF_UP).longValueExact();
    assertThat(item.at("/cautious/profit").asLong()).isEqualTo(cautious);
    assertThat(route.at("/route/cautious/profit").asLong()).isEqualTo(cautious);
    assertThat(item.path("stops").size()).isEqualTo(found.stops().size());
    assertThat(item.at("/ships/0/count").asInt()).isEqualTo(1);
    assertThat(route.at("/route/profit").asLong()).isEqualTo(profit);
    assertThat(route.at("/route/index").asInt()).isZero();
    assertThat(route.path("dataVersion").asString()).isEqualTo(JobsForSaving.DATA_VERSION);
    assertThat(route.at("/request/maxStops").asInt()).isEqualTo(3);
  }

  @Test
  void aRouteMarksNoEstimateWhoseReasonItsShipsConceal() throws Exception {
    RouteContent content =
        new RouteContent(
            JobsForSaving.REQUEST,
            JobsForSaving.SHIPS,
            made.routeWithoutReasons(),
            JobsForSaving.DATA_VERSION);
    UUID id =
        context
            .getBean(SavedRouteService.class)
            .save(world.member(), content, new SavedRouteLabel("Iron run", null))
            .id();

    JsonNode listed = assertAnswers(world.read(SAVED, READ), 200).at("/items/0/duration/estimated");
    JsonNode opened =
        assertAnswers(world.read(SAVED + "/" + id, READ), 200).at("/route/duration/estimated");

    assertThat(List.of(listed, opened))
        .allSatisfy(mark -> assertThat(mark.booleanValue()).isFalse());
  }

  @Test
  void aRouteTellsTheLastPriceSyncWhileItsDataIsInForce() throws Exception {
    String id = saved(job(made.route()));
    String syncedAt = world.syncPrices().toString();

    assertThat(assertAnswers(world.read(SAVED + "/" + id, READ), 200).has("dataAt")).isFalse();
    assertThat(assertAnswers(world.read(SAVED, READ), 200).at("/items/0").has("dataAt")).isFalse();

    jdbc.update(
        "UPDATE trade_route_saved SET data_version = ? WHERE id = ?",
        syncs.current().dataVersion(),
        UUID.fromString(id));
    MockHttpServletResponse detail = world.read(SAVED + "/" + id, READ);
    ExchangePublishedSchemas.assertMatches(
        "saved-trade-route.schema.json", detail.getContentAsString(), "the route");
    MockHttpServletResponse list = world.read(SAVED, READ);
    ExchangePublishedSchemas.assertMatches(
        "saved-trade-route-list.schema.json", list.getContentAsString(), "the list");
    assertThat(assertAnswers(detail, 200).path("dataAt").asString()).isEqualTo(syncedAt);
    assertThat(assertAnswers(list, 200).at("/items/0/dataAt").asString()).isEqualTo(syncedAt);
  }

  @Test
  void aSavedRouteTellsHowThePricesMovedToday() throws Exception {
    TradeRoute found = made.route();
    UUID terminal = committed.terminal(found.stops().getFirst().terminalId());
    UUID commodity = committed.material(found.stops().getFirst().trades().getFirst().commodityId());
    jdbc.update("INSERT INTO terminal (id, name) VALUES (?, ?)", terminal, "Desk " + terminal);
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type) VALUES (?, ?, 'RAW', 'SCU')",
        commodity,
        "Ore " + commodity);
    jdbc.update(
        "INSERT INTO material_price (id, material_id, terminal_id, price_sell, date_modified)"
            + " VALUES (?, ?, ?, 160, now())",
        UUID.randomUUID(),
        commodity,
        terminal);
    CommittedTradeMarket.reported(jdbc, terminal, commodity, "160", "175");
    String id = saved(job(found));

    JsonNode route = assertAnswers(world.read(SAVED + "/" + id, READ), 200);

    assertThat(route.at("/route/stops/0/trades/0/priceRange/state").asString()).isEqualTo("MOVED");
  }

  @Test
  void aRouteWithAHangarShipIsReadOnlyWithTheHangarScope() throws Exception {
    RouteRequest request = hangarRequest();
    UUID id =
        savedInTheWeb(
            JobsForSaving.ended(jobs, webOwner(), made.route(), request, hangarShips(request)));

    assertRefused(world.read(SAVED + "/" + id, READ), 403, "SCOPE_MISSING");
    JsonNode route = assertAnswers(world.read(SAVED + "/" + id, READ + "," + HANGAR), 200);
    assertThat(route.at("/request/ships/0/hangarShip").asString())
        .isEqualTo(String.valueOf(request.ships().getFirst().hangarShipId()));
    MockHttpServletResponse list = world.read(SAVED, READ);
    ExchangePublishedSchemas.assertMatches(
        "saved-trade-route-list.schema.json", list.getContentAsString(), "the list");
    JsonNode withheld = assertAnswers(list, 200).at("/items/0");
    assertThat(withheld.path("figuresWithheld").asBoolean()).isTrue();
    assertThat(withheld.path("cautious").isNull()).isTrue();
    assertThat(list.getContentAsString())
        .doesNotContain(String.valueOf(request.ships().getFirst().hangarShipId()));
  }

  @Test
  void readingARouteDoesNotCountAsOpeningIt() throws Exception {
    String id = saved(job(made.route()));
    jdbc.update(
        "UPDATE trade_route_saved SET last_opened_at = '2954-01-01T00:00:00Z' WHERE id = ?",
        UUID.fromString(id));

    assertAnswers(world.read(SAVED + "/" + id, READ), 200);

    assertThat(assertAnswers(world.read(SAVED, READ), 200).at("/items/0/lastOpenedAt").asString())
        .isEqualTo("2954-01-01T00:00:00Z");
  }

  @Test
  void nameAndContentMoveACounterEach_andAStaleOneChangesNothing() throws Exception {
    String id = saved(job(made.route()));
    TradeRoute newer = made.route();

    JsonNode renamed =
        assertAnswers(change(id, "label", "{\"name\":\"Slow\",\"labelVersion\":0}"), 200);
    JsonNode replaced = assertAnswers(change(id, "content", content(job(newer), 0)), 200);

    assertThat(renamed.path("labelVersion").asLong()).isEqualTo(1);
    assertThat(renamed.path("contentVersion").asLong()).isZero();
    assertThat(replaced.path("labelVersion").asLong()).isEqualTo(1);
    assertThat(replaced.path("contentVersion").asLong()).isEqualTo(1);
    assertRefused(
        change(id, "label", "{\"name\":\"Late\",\"labelVersion\":0}"), 409, "OPTIMISTIC_LOCK");
    assertRefused(change(id, "content", content(job(made.route()), 0)), 409, "OPTIMISTIC_LOCK");
    assertRefused(change(id, "delete", "{\"contentVersion\":0}"), 409, "OPTIMISTIC_LOCK");
    JsonNode kept = assertAnswers(world.read(SAVED + "/" + id, READ), 200);
    assertThat(kept.path("name").asString()).isEqualTo("Slow");
    assertThat(kept.path("note").isNull()).isTrue();
    assertThat(kept.at("/route/stops").size()).isEqualTo(newer.stops().size());
  }

  @Test
  void aDeletedRouteIsGone_andEveryWriteIsAuditedWithTheClient() throws Exception {
    String id = saved(job(made.route()));
    assertAnswers(change(id, "label", "{\"name\":\"Slow\",\"labelVersion\":0}"), 200);
    assertAnswers(change(id, "content", content(job(made.route()), 0)), 200);

    JsonNode deleted = assertAnswers(change(id, "delete", "{\"contentVersion\":1}"), 200);

    assertThat(deleted.path("id").asString()).isEqualTo(id);
    assertRefused(world.read(SAVED + "/" + id, READ), 404, "TRADE_ROUTE_NOT_FOUND");
    List<Map<String, Object>> trail =
        jdbc.queryForList(
            "SELECT event_type, client_id, details FROM audit_event WHERE actor_user_id = ?",
            world.member());
    assertThat(trail)
        .extracting(row -> row.get("event_type"))
        .containsExactlyInAnyOrder(
            "SAVED_ROUTE_CREATED",
            "SAVED_ROUTE_LABEL_CHANGED",
            "SAVED_ROUTE_CONTENT_REPLACED",
            "SAVED_ROUTE_DELETED");
    assertThat(trail)
        .allSatisfy(row -> {
          assertThat(row.get("client_id")).isEqualTo(world.client());
          assertThat(String.valueOf(row.get("details"))).doesNotContain("Slow", "Iron run");
        });
  }

  @Test
  void anotherMembersRouteAnswersLikeAMissingOne() throws Exception {
    String id = saved(job(made.route()));
    UUID stranger = world.member(Roles.KRT_MEMBER);

    assertRefused(
        world.perform(get(PATH + SAVED + "/" + id), stranger, world.client(), READ),
        404,
        "TRADE_ROUTE_NOT_FOUND");
    assertThat(
            assertAnswers(world.perform(get(PATH + SAVED), stranger, world.client(), READ), 200)
                .path("items")
                .size())
        .isZero();
    String missing = UUID.randomUUID().toString();
    assertRefused(world.read(SAVED + "/" + missing, READ), 404, "TRADE_ROUTE_NOT_FOUND");
    assertRefused(
        change(missing, "delete", "{\"contentVersion\":0}"), 404, "TRADE_ROUTE_NOT_FOUND");
  }

  @Test
  void onlyARouteOfAJobOfTheSameClientIsSaved() throws Exception {
    RouteBase web =
        JobsForSaving.ended(jobs, new JobOwner(world.member(), RouteJobChannel.WEB), made.route());
    RouteBase own = job(made.route());

    assertRefused(save(web, "Web's", null), 404, "TRADE_ROUTE_JOB_EXPIRED");
    assertRefused(
        save(new RouteBase(own.jobId(), 4), "No such", null), 409, "TRADE_ROUTE_BASE_NOT_USABLE");
    assertThat(assertAnswers(world.read(SAVED, READ), 200).path("items").size()).isZero();
  }

  @Test
  void theFiftyFirstRouteIsRefused_andTheListReadsAsOftenAsForOne() throws Exception {
    RouteBase source = job(made.route());
    assertAnswers(save(source, "first", null), 201);
    long one = statementsOfTheList();
    for (int number = 1; number < MAX_PER_MEMBER; number++) {
      assertAnswers(save(source, "same name", null), 201);
    }

    assertRefused(save(source, "one more", null), 409, "TRADE_ROUTE_SAVED_LIMIT_REACHED");

    assertThat(statementsOfTheList()).isEqualTo(one);
  }

  @Test
  void aRouteCountingAStoredLoadoutIsListedWithoutFigures_andClosedToEveryWrite() throws Exception {
    UUID ship = UUID.randomUUID();
    RouteJobShip outfitted =
        new RouteJobShip(
            UUID.randomUUID(),
            ship,
            64,
            new RouteShipValues(64, List.of(), false, null),
            new RouteJobLoadout(UUID.randomUUID(), false, List.of()));
    RouteBase web =
        JobsForSaving.ended(
            jobs, webOwner(), made.route(), JobsForSaving.REQUEST, List.of(outfitted));
    UUID id = savedInTheWeb(web);

    MockHttpServletResponse list = world.read(SAVED, READ);

    JsonNode item = assertAnswers(list, 200).at("/items/0");
    ExchangePublishedSchemas.assertMatches(
        "saved-trade-route-list.schema.json", list.getContentAsString(), "the list");
    assertThat(item.path("figuresWithheld").asBoolean()).isTrue();
    assertThat(item.path("profit").isNull()).isTrue();
    assertThat(item.path("duration").isNull()).isTrue();
    assertThat(item.path("profitPerHour").isNull()).isTrue();
    assertRefused(world.read(SAVED + "/" + id, READ), 403, "SCOPE_MISSING");
    for (String write : List.of("label", "content", "delete")) {
      String body =
          switch (write) {
            case "label" -> "{\"name\":\"Slow\",\"labelVersion\":0}";
            case "content" -> content(job(made.route()), 0);
            default -> "{\"contentVersion\":0}";
          };
      assertRefused(change(id.toString(), write, body), 403, "SCOPE_MISSING");
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT name || label_version || content_version FROM trade_route_saved"
                    + " WHERE id = ?",
                String.class,
                id))
        .isEqualTo("Outfitted00");
  }

  @ParameterizedTest
  @ValueSource(strings = {" ", "TOO_LONG"})
  void aNameOutsideTheRulesIsRefused(String name) throws Exception {
    String sent = name.equals("TOO_LONG") ? "x".repeat(81) : name;

    assertThat(save(job(made.route()), sent, null).getStatus()).isEqualTo(400);
  }

  @Test
  void theReadScopeWritesNothing_andThePlanScopeReadsNothing() throws Exception {
    RouteBase source = job(made.route());

    assertRefused(world.send(SAVED, create(source, "Mine", null), READ), 403, "SCOPE_MISSING");
    assertRefused(world.read(SAVED, PLAN), 403, "SCOPE_MISSING");
  }

  @Test
  void theFamilyIsClosedWhileTheToolIsOff() throws Exception {
    world.switchTool(false);

    assertRefused(world.read(SAVED, READ), 404, "TRADE_ROUTES_DISABLED");
  }

  /** Reads the list once uncounted first, so that the count meets no kept data past its age. */
  private long statementsOfTheList() throws Exception {
    assertAnswers(world.read(SAVED, READ), 200);
    return StatementCounter.preparedBy(() -> assertAnswers(world.read(SAVED, READ), 200));
  }

  @NotNull
  private JobOwner webOwner() {
    return new JobOwner(world.member(), RouteJobChannel.WEB);
  }

  @NotNull
  private UUID savedInTheWeb(@NotNull RouteBase source) {
    return context
        .getBean(SavedRouteService.class)
        .save(webOwner(), new SavedRouteCreateRequest(source, "Outfitted", null, null))
        .id();
  }

  @NotNull
  private RouteBase job(@NotNull TradeRoute found) {
    return JobsForSaving.ended(
        jobs, new JobOwner(world.member(), new RouteJobChannel(world.client())), found);
  }

  @NotNull
  private String saved(@NotNull RouteBase source) throws Exception {
    return assertAnswers(save(source, "Iron run", null), 201).path("id").asString();
  }

  @NotNull
  private MockHttpServletResponse save(
      @NotNull RouteBase source, @NotNull String name, @Nullable String note) throws Exception {
    return world.send(SAVED, create(source, name, note), BOTH);
  }

  @NotNull
  private MockHttpServletResponse change(
      @NotNull String id, @NotNull String change, @NotNull String body) throws Exception {
    return world.send(SAVED + "/" + id + "/" + change, body, BOTH);
  }

  @NotNull
  private static String create(
      @NotNull RouteBase source, @NotNull String name, @Nullable String note) {
    return """
    {"jobId":"%s","routeIndex":%d,"name":"%s","note":%s}\
    """
        .formatted(
            source.jobId(), source.routeIndex(), name, note == null ? "null" : "\"" + note + "\"");
  }

  @NotNull
  private static String content(@NotNull RouteBase source, long version) {
    return """
    {"jobId":"%s","routeIndex":%d,"contentVersion":%d}\
    """
        .formatted(source.jobId(), source.routeIndex(), version);
  }
}
