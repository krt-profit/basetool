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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.platform.internal.JacksonConfig;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.PriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChangeLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDetour;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegPoint;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegSection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTunnel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/** What a job stores of its routes, with the application's own mapper. */
class StoredRouteTest {

  private static final int STOPS = 10;
  private static final int SHIPS = 10;
  private static final int LOTS = 20;
  private static final int ROUTES = 5;

  /** The size the sizing of the shared Redis counts with (REQ-OPS-018). */
  private static final int MOST_BYTES = 128 * 1024;

  private final RandomGenerator random = RandomGenerator.of("L64X128MixRandom");

  @Test
  void aFullRouteSurvivesTheStoreAndKeepsToTheSizeTheRedisIsSizedFor() {
    TradeRouteResult result =
        TradeRouteResult.ofRoutes("2954-06-15T12:00:00Z/4711", listed(ROUTES, _ -> route()));

    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
        .withUserConfiguration(JacksonConfig.class)
        .run(context -> {
          JsonMapper json = context.getBean(JsonMapper.class);
          String stored = CompactJson.write(json, result);

          assertThat(CompactJson.read(json, stored, TradeRouteResult.class)).contains(result);
          assertThat(stored.getBytes(StandardCharsets.UTF_8)).hasSizeLessThan(MOST_BYTES);
        });
  }

  private TradeRoute route() {
    List<TradeRouteLot> lots = listed(LOTS, this::lot);
    return new TradeRoute(
        name() + " - " + name(),
        amount(),
        random.nextDouble(9_000),
        amount(),
        amount(),
        amount(),
        3,
        time(),
        true,
        true,
        listed(STOPS, _ -> stop()),
        listed(STOPS, _ -> leg()),
        lots,
        listed(
            SHIPS,
            _ -> new TradeRouteShare(UUID.randomUUID(), amount(), amount(), amount(), amount())),
        List.of(new RouteMark(UUID.randomUUID(), UUID.randomUUID(), TradeSide.PURCHASE, 12)),
        Set.of(UUID.randomUUID()),
        Set.of(UUID.randomUUID()),
        new TradeRouteChange(true, figures(), listed(LOTS, _ -> line())));
  }

  private TradeRouteStop stop() {
    return new TradeRouteStop(
        UUID.randomUUID(),
        name(),
        name(),
        name(),
        "Stanton",
        LocationKind.CITY,
        Set.of(StopViolation.values()[0]),
        true,
        true,
        listed(4, _ -> trade()),
        random.nextDouble(900),
        random.nextDouble(900),
        random.nextDouble(900),
        Set.of(StopEstimate.values()[0]));
  }

  private TradeRouteTrade trade() {
    return new TradeRouteTrade(
        UUID.randomUUID(),
        name(),
        TradeSide.SALE,
        random.nextInt(9_000),
        perShip(),
        amount(),
        random.nextInt(9_000),
        PriceAge.FRESH,
        time(),
        true);
  }

  private TradeRouteLeg leg() {
    return new TradeRouteLeg(
        random.nextDouble(900),
        random.nextDouble(1e12),
        null,
        Set.of(TravelEstimate.values()[0]),
        listed(5, _ -> new TradeRouteLegPoint(UUID.randomUUID(), name(), name())),
        listed(
            3,
            _ ->
                new TradeRouteLegSection(
                    TradeRouteLegSection.Kind.values()[0],
                    random.nextDouble(1e12),
                    new TradeRouteTunnel("Stanton", "Pyro"))),
        new TradeRouteDetour(List.of(), 12.5, 1e9));
  }

  private TradeRouteLot lot(int number) {
    int buy = number % (STOPS - 1);
    return new TradeRouteLot(UUID.randomUUID(), buy, buy + 1, perShip(), amount(), amount());
  }

  private TradeRouteChangeLine line() {
    return new TradeRouteChangeLine(
        TradeRouteChangeLine.Status.values()[0],
        UUID.randomUUID(),
        name(),
        UUID.randomUUID(),
        name(),
        UUID.randomUUID(),
        name(),
        random.nextInt(9_000),
        random.nextInt(9_000),
        perShip(),
        perShip());
  }

  private TradeRouteFigures figures() {
    return new TradeRouteFigures(amount(), 1.5, amount(), listed(SHIPS, _ -> amount()));
  }

  private List<Integer> perShip() {
    return listed(SHIPS, _ -> random.nextInt(900));
  }

  private BigDecimal amount() {
    return BigDecimal.valueOf(random.nextLong(9_000_000_000L), 2);
  }

  private String name() {
    return "Terminal " + Long.toString(random.nextLong(Long.MAX_VALUE), Character.MAX_RADIX);
  }

  private Instant time() {
    return Instant.ofEpochSecond(random.nextLong(4_000_000_000L));
  }

  private static <T> List<T> listed(int count, IntFunction<T> made) {
    return IntStream.range(0, count).mapToObj(made).toList();
  }
}
