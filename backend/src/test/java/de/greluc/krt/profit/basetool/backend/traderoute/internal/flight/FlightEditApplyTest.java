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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.EditedFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** What happens to an edit's result when the flight moved on meanwhile (REQ-TRADE-146). */
@SpringBootTest
class FlightEditApplyTest {

  @Autowired private ApplicationContext context;
  @Autowired private FlightRoutes routes;
  @Autowired private FlightChanges changes;
  @Autowired private JdbcTemplate jdbc;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private FlightWorld world;
  private RouteRequest request;
  private MemberFlight flight;
  private FlightBase seen;
  private TradeRouteResult edited;

  @BeforeEach
  void setUp() {
    world = new FlightWorld(context, committed);
    request = world.request(null);
    flight = world.flying(request, world.market.a, world.market.c);
    seen = routes.read(FlightWorld.baseOf(flight), world.owner);
    edited = world.planned(request, world.market.a, world.market.b, world.market.c).result();
  }

  @Test
  void aTickTheEditedRoutePlansAlikeDoesNotStopIt() {
    world.tick(flight, bought());

    TradeRouteResult applied = apply(edited);

    assertThat(applied.refusal()).isNull();
    MemberFlight now = changes.show(world.member());
    assertThat(FlightWorld.terminals(now))
        .containsExactly(world.market.a, world.market.b, world.market.c);
    assertThat(FlightWorld.job(now, 0, world.market.ore, TradeSide.PURCHASE).actualScu())
        .isEqualTo(100);
  }

  @Test
  void aTickThatChangedTheRouteStopsIt() {
    MemberFlight ticked = world.tick(flight, bought(), 60, null);

    TradeRouteResult refused = apply(edited);

    assertThat(refused.refusal()).isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED);
    assertThat(changes.show(world.member()))
        .usingRecursiveComparison()
        .ignoringFields("change")
        .isEqualTo(ticked);
  }

  @Test
  void aDeviatingTickStopsItAlsoWhenNothingWasPlannedAnew() {
    jdbc.update(
        "UPDATE trade_route_flight_loading SET actual_scu = 60, actual_price = planned_price"
            + " WHERE id = ?",
        bought().id());

    TradeRouteResult refused = apply(edited);

    assertThat(refused.refusal()).isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED);
  }

  @Test
  void aStopReachedMeanwhileStopsAnEditThatReplacesIt() {
    UUID end = world.market.d;
    TradeRouteResult elsewhere = world.planned(request, world.market.a, end).result();
    MemberFlight arrived = world.on(flight, 2);

    TradeRouteResult refused = apply(elsewhere);

    assertThat(refused.refusal()).isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED);
    assertThat(changes.show(world.member())).isEqualTo(arrived);
  }

  @Test
  void aStepBackBeforeTheStopItPlannedFromStopsIt() {
    MemberFlight towards = world.on(flight, 1);
    seen = routes.read(FlightWorld.baseOf(towards), world.owner);
    MemberFlight back = world.back(towards);

    TradeRouteResult refused = apply(edited);

    assertThat(refused.refusal()).isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED);
    assertThat(changes.show(world.member())).isEqualTo(back);
  }

  @Test
  void theFlightKeepsTheLastFullPlanOverANewPlanThatIsUndone() {
    UUID start = world.market.a;
    TradeRoute without = kept(flight, start, world.market.b);
    assertThat(without.lots()).isEmpty();
    world.edited(changes.show(world.member()), start, world.market.b);
    MemberFlight undone =
        changes.undo(world.writer, flight.id(), changes.show(world.member()).routeCounter());

    TradeRoute back = kept(undone, start, world.market.c);

    assertThat(back.lots()).isEqualTo(flight.route().lots());
  }

  @Test
  void aFlightStartedFromACutPlanDoesNotKnowThePlanBeforeIt() {
    RouteJob cut =
        world.cut(
            world.planned(request, world.market.a, world.market.c), world.market.a, world.market.b);
    world.abandon(flight);

    MemberFlight fromCut = world.flying(cut);

    assertThat(kept(fromCut, world.market.a, world.market.c).lots()).isEmpty();
  }

  private TradeRoute kept(MemberFlight seen, UUID... terminals) {
    return Objects.requireNonNull(world.cut(seen, terminals).result())
        .routes()
        .getFirst();
  }

  @Test
  void anEditNobodyWaitsForChangesNothing() {
    assertThat(
            routes.apply(
                EditedFlight.of(seen, RouteJobKind.REPLAN),
                world.owner,
                request,
                edited,
                () -> false))
        .isEmpty();

    assertThat(changes.show(world.member())).isEqualTo(flight);
  }

  private TradeRouteResult apply(TradeRouteResult result) {
    return routes
        .apply(EditedFlight.of(seen, RouteJobKind.REPLAN), world.owner, request, result, () -> true)
        .orElseThrow();
  }

  private FlightLoadingJob bought() {
    return FlightWorld.job(flight, 0, world.market.ore, TradeSide.PURCHASE);
  }
}
