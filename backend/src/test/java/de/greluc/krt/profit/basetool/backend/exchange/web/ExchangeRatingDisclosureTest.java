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

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.PLAN;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.READ;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.WRITE;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.assertAnswers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingService;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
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

/** An exchange client reads an aggregate only while enough members report (REQ-TRADE-125). */
@SpringBootTest
class ExchangeRatingDisclosureTest {

  private static final String FLY = "exchange.traderoutes.fly";
  private static final String RATINGS = "exchange.stopratings.read";
  private static final List<String> RATED = List.of("danger", "bugs", "availability");

  @Autowired private WebApplicationContext context;
  @Autowired private StopRatingService ratings;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;
  private CommittedTradeMarket market;
  private List<UUID> reporters;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
    market = new CommittedTradeMarket(context, committed);
    reporters = Stream.generate(() -> world.member(Roles.KRT_MEMBER)).limit(5).toList();
    for (UUID reporter : reporters) {
      ratings.report(reporter, new StopRatingRequest(RatingObject.danger(market.station), 4));
      ratings.report(reporter, new StopRatingRequest(RatingObject.bugs(market.a), 4));
      ratings.report(
          reporter,
          new StopRatingRequest(
              RatingObject.availability(market.a, market.ore, TradeSide.PURCHASE), 50));
      jdbc.update(
          "UPDATE trade_route_stop_rating SET reported_at = reported_at - INTERVAL '2 hours'"
              + " WHERE user_id = ?",
          reporter);
    }
    market.publish();
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void theDistributionAndThenTheAggregateLeaveEveryAnswerWithTheMemberWhoMadeThemEnough()
      throws Exception {
    String job = planned();
    String saved =
        assertAnswers(
                world.send(
                    "/saved-routes",
                    "{\"jobId\":\"%s\",\"routeIndex\":0,\"name\":\"Rated\",\"note\":null}"
                        .formatted(job),
                    READ + "," + WRITE),
                201)
            .path("id")
            .asString();
    assertAnswers(
        world.send(
            "/flight",
            "{\"startId\":\"%s\",\"jobId\":\"%s\",\"routeIndex\":0}"
                .formatted(UUID.randomUUID(), job),
            FLY),
        201);
    List<Answer> answers =
        List.of(
            new Answer("/jobs/" + job, PLAN, "/result/routes/0/stops/0"),
            new Answer("/saved-routes/" + saved, READ, "/route/stops/0"),
            new Answer("/flight", FLY, "/route/stops/0"));

    assertShown(answers, true, true);

    withdraw(reporters.getFirst());
    assertShown(answers, true, false);

    withdraw(reporters.get(1));
    assertShown(answers, true, false);

    withdraw(reporters.get(2));
    assertShown(answers, false, false);
  }

  private void withdraw(@NotNull UUID reporter) {
    ratings.own(reporter).forEach(report -> ratings.delete(reporter, report.id()));
  }

  private void assertShown(@NotNull List<Answer> answers, boolean value, boolean distribution)
      throws Exception {
    for (Answer answer : answers) {
      JsonNode stop = stopOf(answer);
      assertThat(RATED)
          .as(answer.path())
          .allSatisfy(rating -> {
            assertThat(isShown(stop, rating)).isEqualTo(value);
            assertThat(isSpread(stop, rating)).isEqualTo(distribution);
          });
    }
    String rated = ratedText();
    if (value) {
      assertThat(rated).contains(market.stationName, market.a.toString());
    } else {
      assertThat(rated).doesNotContain(market.stationName, market.a.toString());
    }
    assertThat(rated.contains("\"percent\"")).isEqualTo(distribution);
  }

  @NotNull
  private String ratedText() throws Exception {
    MockHttpServletResponse answer = world.read("/stop-ratings", RATINGS);
    assertAnswers(answer, 200);
    ExchangePublishedSchemas.assertMatches(
        "stop-ratings.schema.json", answer.getContentAsString(), "the aggregates");
    return answer.getContentAsString();
  }

  @NotNull
  private JsonNode stopOf(@NotNull Answer answer) throws Exception {
    JsonNode stop = assertAnswers(world.read(answer.path(), answer.scope()), 200).at(answer.stop());
    assertThat(stop.at("/terminal/bt").asString()).isEqualTo(market.a.toString());
    return stop;
  }

  private static boolean isShown(@NotNull JsonNode stop, @NotNull String rating) {
    return stop.findValues(rating).stream().anyMatch(JsonNode::isObject);
  }

  private static boolean isSpread(@NotNull JsonNode stop, @NotNull String rating) {
    return stop.findValues(rating).stream().anyMatch(shown -> shown.path("distribution").isArray());
  }

  /** Plans one run of ore from A to C. */
  @NotNull
  private String planned() throws Exception {
    String body =
        """
        {"request":{"ships":[{"shipType":{"bt":"%s"},"count":1}]},\
        "stops":[{"terminal":{"bt":"%s"}},{"terminal":{"bt":"%s"}}]}\
        """
            .formatted(world.shipType(100), market.a, market.c);
    String id = assertAnswers(world.send("/jobs/replan", body, PLAN), 202).path("id").asString();
    await()
        .pollInSameThread()
        .until(() -> !assertAnswers(world.read("/jobs/" + id, PLAN), 200).path("endedAt").isNull());
    return id;
  }

  /**
   * An answer with a route over the rated terminal.
   *
   * @param path its path
   * @param scope the scope it needs
   * @param stop where the rated stop stands in it
   */
  private record Answer(@NotNull String path, @NotNull String scope, @NotNull String stop) {}
}
