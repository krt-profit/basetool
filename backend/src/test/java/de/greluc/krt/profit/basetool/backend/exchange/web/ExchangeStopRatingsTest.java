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

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertAnswers;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingService;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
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
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/** The stop ratings of an exchange client (REQ-TXCH-017). */
@SpringBootTest
class ExchangeStopRatingsTest {

  private static final String PATH = "/stop-ratings";
  private static final String MINE = PATH + "/mine";
  private static final String REPORTS = PATH + "/reports";
  private static final String READ = "exchange.stopratings.read";
  private static final String WRITE = "exchange.stopratings.write";
  private static final int ENOUGH = 3;

  @Autowired private WebApplicationContext context;
  @Autowired private StopRatingService web;
  @Autowired private TradeRouteProperties properties;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;
  private CommittedTradeMarket market;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
    market = new CommittedTradeMarket(context, committed);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void aReportStoresTheClientAsItsOriginAndShowsItNowhere() throws Exception {
    final long audited = auditRows();

    MockHttpServletResponse answer = report(offer(market.a, market.ore, "PURCHASE", 50));

    JsonNode stored = assertAnswers(answer, 200);
    ExchangePublishedSchemas.assertMatches(
        "stop-rating-write.schema.json#/$defs/reported",
        answer.getContentAsString(),
        "the stored report");
    assertThat(stored.at("/terminal/bt").asString()).isEqualTo(market.a.toString());
    assertThat(stored.at("/commodity/bt").asString()).isEqualTo(market.ore.toString());
    assertThat(stored.path("value").asInt()).isEqualTo(50);
    assertThat(origins()).containsExactly(world.client());
    assertThat(auditRows()).isEqualTo(audited);
    MockHttpServletResponse mine = world.read(MINE, READ);
    ExchangePublishedSchemas.assertMatches(
        "stop-rating-reports.schema.json", mine.getContentAsString(), "the own reports");
    assertThat(assertAnswers(mine, 200).at("/items/0")).isEqualTo(stored);
    assertThat(mine.getContentAsString()).doesNotContain(world.client());
  }

  @Test
  void aSecondReportOnTheSameDayReplacesTheFirst_whicheverWayItCame() throws Exception {
    web.report(world.member(), new StopRatingRequest(RatingObject.bugs(market.a), 1));

    JsonNode second = assertAnswers(report(bugs(market.a, 4)), 200);

    JsonNode mine = assertAnswers(world.read(MINE, READ), 200).path("items");
    assertThat(mine.size()).isEqualTo(1);
    assertThat(mine.at("/0/id")).isEqualTo(second.path("id"));
    assertThat(mine.at("/0/value").asInt()).isEqualTo(4);
    assertThat(origins()).containsExactly(world.client());
  }

  @Test
  void theDangerOfATerminalIsThatOfItsPlace() throws Exception {
    JsonNode stored =
        assertAnswers(
            report(
                "{\"scale\":\"DANGER\",\"terminal\":{\"bt\":\"%s\"},\"value\":3}"
                    .formatted(market.a)),
            200);

    assertThat(stored.at("/place/name").asString()).isEqualTo(market.stationName);
    assertThat(stored.path("terminal").isNull()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT place_id FROM trade_route_stop_rating WHERE user_id = ?",
                UUID.class,
                world.member()))
        .isEqualTo(market.station);
    JsonNode nowhere =
        assertRefused(
            report(
                "{\"scale\":\"DANGER\",\"terminal\":{\"bt\":\"%s\"},\"value\":3}"
                    .formatted(market.b)),
            400,
            "TRADE_ROUTE_UNKNOWN_REFERENCE");
    assertThat(nowhere.path("pointer").asString()).isEqualTo("/terminal");
  }

  @Test
  void theAggregatesNameNobody() throws Exception {
    List<UUID> others =
        Stream.generate(() -> world.member(Roles.KRT_MEMBER)).limit(ENOUGH).toList();
    for (UUID other : others) {
      web.report(other, new StopRatingRequest(RatingObject.danger(market.station), 2));
      web.report(other, new StopRatingRequest(RatingObject.bugs(market.b), 5));
      web.report(
          other,
          new StopRatingRequest(
              RatingObject.availability(market.a, market.ore, TradeSide.PURCHASE), 0));
      jdbc.update(
          "UPDATE trade_route_stop_rating SET reported_at = reported_at - INTERVAL '2 hours'"
              + " WHERE user_id = ?",
          other);
    }
    market.publish();

    MockHttpServletResponse answer = world.read(PATH, READ);

    JsonNode ratings = assertAnswers(answer, 200);
    ExchangePublishedSchemas.assertMatches(
        "stop-ratings.schema.json", answer.getContentAsString(), "the aggregates");
    assertThat(ratings.path("dataVersion").asString()).isNotBlank();
    JsonNode place = only(ratings.path("places"), "/place/name", market.stationName).path("danger");
    assertThat(place.path("value").asDouble()).isEqualTo(2.0);
    assertThat(place.path("members").asInt()).isEqualTo(ENOUGH);
    assertThat(
            only(ratings.path("terminals"), "/terminal/bt", market.b.toString())
                .at("/bugs/value")
                .asDouble())
        .isEqualTo(5.0);
    JsonNode stock = only(ratings.path("terminals"), "/terminal/bt", market.a.toString());
    assertThat(stock.path("bugs").isNull()).isTrue();
    assertThat(stock.at("/availability/0/commodity/bt").asString())
        .isEqualTo(market.ore.toString());
    assertThat(stock.at("/availability/0/rating/value").asInt()).isZero();
    assertThat(answer.getContentAsString())
        .doesNotContain(others.stream().map(UUID::toString).toList())
        .doesNotContain("\"own\"");
    assertThat(assertAnswers(world.read(MINE, READ), 200).path("items").size()).isZero();
  }

  @Test
  void aMemberDeletesOwnReportsOnly() throws Exception {
    String own = assertAnswers(report(bugs(market.a, 2)), 200).path("id").asString();
    UUID other = world.member(Roles.KRT_MEMBER);
    web.report(other, new StopRatingRequest(RatingObject.bugs(market.a), 2));
    UUID foreign = web.own(other).getFirst().id();

    for (UUID id : List.of(foreign, UUID.randomUUID())) {
      assertRefused(world.send(REPORTS + "/" + id + "/delete", "{}", WRITE), 404, "NOT_FOUND");
    }
    JsonNode deleted = assertAnswers(world.send(REPORTS + "/" + own + "/delete", "{}", WRITE), 200);

    assertThat(deleted.path("id").asString()).isEqualTo(own);
    assertThat(assertAnswers(world.read(MINE, READ), 200).path("items").size()).isZero();
    assertThat(web.own(other)).hasSize(1);
  }

  @Test
  void aReportOutsideTheMarketIsRefusedAsInTheWeb() throws Exception {
    assertThat(
            assertRefused(
                    report("{\"scale\":\"BUGS\",\"terminal\":{\"uexId\":2000000001},\"value\":2}"),
                    400,
                    "TRADE_ROUTE_UNKNOWN_REFERENCE")
                .path("pointer")
                .asString())
        .isEqualTo("/terminal");
    assertThat(
            assertRefused(
                    report(offer(market.a, UUID.randomUUID(), "PURCHASE", 50)),
                    400,
                    "TRADE_ROUTE_UNKNOWN_REFERENCE")
                .path("pointer")
                .asString())
        .isEqualTo("/commodity");
    assertAnswers(report(offer(market.a, market.ore, "SALE", 50)), 400);
    assertThat(origins()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"scale\":\"BUGS\",\"terminal\":{\"bt\":\"%s\"},\"value\":6}",
        "{\"scale\":\"BUGS\",\"terminal\":{\"bt\":\"%s\"},\"side\":\"SALE\",\"value\":2}",
        "{\"scale\":\"AVAILABILITY\",\"terminal\":{\"bt\":\"%s\"},\"value\":50}",
        "{\"scale\":\"BUGS\",\"value\":2}"
      })
  void aMalformedReportIsRefused(String body) throws Exception {
    JsonNode problem = assertAnswers(report(body.replace("%s", market.a.toString())), 400);

    assertThat(problem.path("code").asString()).isIn("VALIDATION_FAILED", "CONSTRAINT_VIOLATION");
    assertThat(origins()).isEmpty();
  }

  @Test
  void theHoursReportsAreOneBudgetWithTheWeb() throws Exception {
    StopRatingRequest request = new StopRatingRequest(RatingObject.bugs(market.a), 2);
    for (int report = 0; report < properties.ratings().reportBudget(); report++) {
      web.report(world.member(), request);
    }

    MockHttpServletResponse limited = report(bugs(market.a, 3));

    assertRefused(limited, 429, "RATE_LIMIT_EXCEEDED");
    assertThat(limited.getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();
  }

  @Test
  void eachRouteNeedsItsScope() throws Exception {
    assertRefused(world.read(PATH, WRITE), 403, "SCOPE_MISSING");
    assertRefused(world.read(MINE, WRITE), 403, "SCOPE_MISSING");
    assertRefused(world.send(REPORTS, bugs(market.a, 2), READ), 403, "SCOPE_MISSING");
    assertRefused(
        world.send(REPORTS + "/" + UUID.randomUUID() + "/delete", "{}", READ),
        403,
        "SCOPE_MISSING");
  }

  @NotNull
  private MockHttpServletResponse report(@NotNull String body) throws Exception {
    return world.send(REPORTS, body, WRITE);
  }

  @NotNull
  private static String bugs(@NotNull UUID terminal, int value) {
    return "{\"scale\":\"BUGS\",\"terminal\":{\"bt\":\"%s\"},\"value\":%d}"
        .formatted(terminal, value);
  }

  @NotNull
  private static String offer(
      @NotNull UUID terminal, @NotNull UUID commodity, @NotNull String side, int value) {
    return ("{\"scale\":\"AVAILABILITY\",\"terminal\":{\"bt\":\"%s\"},"
            + "\"commodity\":{\"bt\":\"%s\"},\"side\":\"%s\",\"value\":%d}")
        .formatted(terminal, commodity, side, value);
  }

  @NotNull
  private List<String> origins() {
    return jdbc.queryForList(
        "SELECT origin FROM trade_route_stop_rating WHERE user_id = ?",
        String.class,
        world.member());
  }

  private long auditRows() {
    Long rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE actor_user_id = ?", Long.class, world.member());
    return rows == null ? 0 : rows;
  }

  @NotNull
  private static JsonNode only(
      @NotNull JsonNode items, @NotNull String pointer, @NotNull String value) {
    List<JsonNode> found =
        StreamSupport.stream(items.spliterator(), false)
            .filter(item -> value.equals(item.at(pointer).asString()))
            .toList();
    assertThat(found).hasSize(1);
    return found.getFirst();
  }
}
