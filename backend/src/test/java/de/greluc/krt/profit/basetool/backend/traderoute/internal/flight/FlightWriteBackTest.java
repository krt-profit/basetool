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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.WhilePlanned;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionFlightWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.web.FlightHistoryController;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/** What a stored route takes over from a flight (REQ-TRADE-148, REQ-TRADE-151). */
@SpringBootTest
class FlightWriteBackTest {

  /** Buys 81 SCU at 100 aUEC and leaves a rest no other figure of the route repeats. */
  private static final long CAPITAL = 8_123;

  private static final String PLANNED_PURCHASE_PRICE = "100";
  private static final String PLANNED_SALE_PRICE = "170";
  private static final String ACTUAL_PURCHASE_PRICE = "97.25";

  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private FlightChanges changes;
  @Autowired private FlightHistoryController history;
  @Autowired private SavedRouteService saved;
  @Autowired private UnitRouteService units;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private FlightWorld world;
  private UUID hangarShip;
  private UUID unit;
  private MemberFlight deviating;

  @BeforeEach
  void setUp() {
    world = new FlightWorld(context, committed);
    unit = unitOf(world.member());
    var type = world.hangar.shipType("Hauler", true, CommittedTradeMarket::makeHauler);
    hangarShip = world.hangar.ship(world.hangar.member("two"), type).getId();
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", world.member(), hangarShip);
    world.market.publish();
    MemberFlight flight =
        world.flying(
            FlightWorld.requestOf(
                new RouteShipEntry(null, null, hangarShip, null, 0, CAPITAL, null, null)),
            world.market.a,
            world.market.c);
    assertThat(flight.route().lots()).singleElement().returns(81, TradeRouteLot::scu);
    world.tick(
        flight,
        FlightWorld.job(flight, 0, world.market.ore, TradeSide.PURCHASE),
        60,
        ACTUAL_PURCHASE_PRICE);
    deviating = changes.show(world.member());
    assertThat(deviating.route().lots())
        .extracting(TradeRouteLot::scu)
        .containsExactlyInAnyOrder(60, 40);
  }

  @Test
  void theMembersOwnRouteHoldsThePlanAndNotWhatWasBought() {
    UUID added = save(saved, deviating);
    UUID replaced = stored();
    saved.replaceContent(
        world.owner,
        replaced,
        new SavedRouteContentRequest(FlightWorld.baseOf(deviating), 0L, null));

    for (UUID route : List.of(added, replaced)) {
      RouteContent content = saved.content(world.member(), route).content();
      planned(content.getRoute());
      assertThat(content.getRequest().ships())
          .singleElement()
          .returns(hangarShip, RouteShipEntry::hangarShipId)
          .returns(CAPITAL, RouteShipEntry::startingCapital);
      assertThat(content.getProfit()).isEqualByComparingTo("5670");
    }
    assertThat(changes.show(world.member())).isEqualTo(deviating);
  }

  @Test
  void aUnitRouteHoldsThePlanWithoutTheHangarShipAndTheCapital() {
    String terminalName = "Trade terminal " + CAPITAL;
    jdbc.update("UPDATE terminal SET name = ? WHERE id = ?", terminalName, world.market.c);
    UUID added = add(units, deviating);
    UUID replaced = add(units, deviating);
    replaceUnit(units, replaced, deviating);

    for (UUID route : List.of(added, replaced)) {
      RouteContent content = signedIn(() -> units.contentOf(world.member(), route));
      planned(content.getRoute());
      assertThat(content.getRequest().ships())
          .singleElement()
          .returns(null, RouteShipEntry::hangarShipId)
          .returns(null, RouteShipEntry::startingCapital);
      assertThat(storedValues(route))
          .contains(terminalName, PLANNED_PURCHASE_PRICE, PLANNED_SALE_PRICE)
          .doesNotContain(String.valueOf(CAPITAL), ACTUAL_PURCHASE_PRICE)
          .noneMatch(value -> value.contains(hangarShip.toString()));
    }
  }

  /** Reads the stored text and numeric values at every depth, independent of decimal scale. */
  @NotNull
  private List<String> storedValues(@NotNull UUID route) {
    return jdbc.queryForList(
        """
        SELECT CASE jsonb_typeof(item)
                 WHEN 'number' THEN trim_scale(item::numeric)::text
                 ELSE item #>> '{}'
               END
          FROM trade_route_unit
         CROSS JOIN LATERAL jsonb_path_query(
             jsonb_build_array(request, ships, route), 'strict $.**') AS fields(item)
         WHERE id = ? AND jsonb_typeof(item) IN ('string', 'number')
        """,
        String.class,
        route);
  }

  @Test
  void theResultOfAnEditInFlightIsStoredNowhereAndIsNoBase() {
    UUID route = stored();
    RouteJob edited = world.edited(deviating, world.market.a, world.market.b, world.market.c);
    assertThat(Objects.requireNonNull(edited.result()).routes().getFirst().lots())
        .anySatisfy(
            lot -> assertThat(lot.purchasePrice()).isEqualByComparingTo(ACTUAL_PURCHASE_PRICE));
    RouteBase result = new RouteBase(edited.id(), 0);
    MemberFlight flight = changes.show(world.member());

    notUsable(
        () -> saved.save(world.owner, new SavedRouteCreateRequest(result, "Flown", null, null)));
    notUsable(() ->
        saved.replaceContent(world.owner, route, new SavedRouteContentRequest(result, 0L, null)));
    notUsable(() ->
        signedIn(() ->
            units.add(
                world.owner, new UnitRouteCreateRequest(unit, result, null, "Flown", null, null))));
    notUsable(() -> world.cut(edited, world.market.a, world.market.c));
    notUsable(() -> world.flying(edited));

    assertThat(saved.content(world.member(), route).summary().contentVersion()).isZero();
    assertThat(changes.show(world.member())).isEqualTo(flight);
  }

  @Test
  void anEndedFlightIsSavedWithAPlanOfItsStops() {
    UUID entry = world.abandon(deviating);

    UUID route =
        signedIn(() ->
                history.saveEndedFlight(
                    entry, new SavedRouteLabel("Ore run", null), world.member()))
            .id();

    planned(saved.content(world.member(), route).content().getRoute());
  }

  @Test
  void stopsWithoutAnyCargoReplaceNoRouteAndLeaveTheFlight() {
    UUID route = stored();
    RouteContent before = saved.content(world.member(), route).content();
    pay("1", "1");
    MemberFlight flight = changes.show(world.member());

    notPlannable(() -> replace(saved, route, flight));
    notPlannable(() -> save(saved, flight));
    notPlannable(() -> add(units, flight));

    assertThat(saved.content(world.member(), route))
        .returns(0L, found -> found.summary().contentVersion())
        .returns(before.getRoute(), found -> found.content().getRoute());
    assertThat(changes.show(world.member())).isEqualTo(flight);
    pay(PLANNED_SALE_PRICE, "80");
    replace(saved, route, flight);
    planned(saved.content(world.member(), route).content().getRoute());
  }

  @Test
  void aStopThatIsGoneReplacesNoRoute() {
    UUID route = stored();
    jdbc.update("UPDATE terminal SET is_visible = false WHERE id = ?", world.market.c);
    world.market.publish();

    notPlannable(() -> replace(saved, route, changes.show(world.member())));

    assertThat(saved.content(world.member(), route).summary().contentVersion()).isZero();
  }

  @Test
  void anUntouchedFlightWithoutCargoReplacesNoRoute() {
    UUID route = stored();
    world.abandon(deviating);
    MemberFlight empty = world.flying(world.market.b, world.market.a);
    assertThat(empty.route().lots()).isEmpty();

    notPlannable(() -> replace(saved, route, empty));
  }

  @Test
  void aFlightThatChangesWhileItsRouteIsPlannedIsStoredNowhere() {
    UUID route = stored();
    UUID unitRoute = add(units, deviating);
    long unitRoutes = count("trade_route_unit");
    long savedRoutes = count("trade_route_saved");

    whileFlightChanges(flight -> replace(service(SavedRouteService.class, flight), route, flight));
    whileFlightChanges(flight -> save(service(SavedRouteService.class, flight), flight));
    whileFlightChanges(flight -> add(service(UnitRouteService.class, flight), flight));
    whileFlightChanges(
        flight -> replaceUnit(service(UnitRouteService.class, flight), unitRoute, flight));

    assertThat(saved.content(world.member(), route).summary().contentVersion()).isZero();
    assertThat(count("trade_route_unit")).isEqualTo(unitRoutes);
    assertThat(count("trade_route_saved")).isEqualTo(savedRoutes);
  }

  @Test
  void aRouteThatChangesWhileTheFlightIsPlannedKeepsItsNewContent() {
    UUID route = stored();
    SavedRouteService slow =
        WhilePlanned.service(
            context, SavedRouteService.class, () -> replace(saved, route, deviating));

    assertThatThrownBy(() -> replace(slow, route, deviating))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);

    assertThat(saved.content(world.member(), route).summary().contentVersion()).isEqualTo(1);
  }

  /** The plan of the whole route at the market's prices, as far as the starting capital reaches. */
  private void planned(@NotNull TradeRoute route) {
    assertThat(route.lots())
        .singleElement()
        .satisfies(lot -> {
          assertThat(lot.commodityId()).isEqualTo(world.market.ore);
          assertThat(lot.scu()).isEqualTo(81);
          assertThat(lot.purchasePrice()).isEqualByComparingTo(PLANNED_PURCHASE_PRICE);
          assertThat(lot.salePrice()).isEqualByComparingTo(PLANNED_SALE_PRICE);
        });
    assertThat(route.change()).isNull();
  }

  /** Lets the member's flight take a new route once the plan of the shown one is made. */
  private <T> T service(@NotNull Class<T> type, @NotNull MemberFlight flight) {
    return WhilePlanned.service(
        context, type, () -> world.edited(flight, world.market.a, world.market.b, world.market.c));
  }

  private void whileFlightChanges(@NotNull Consumer<MemberFlight> storing) {
    MemberFlight flight = changes.show(world.member());
    assertThatThrownBy(() -> storing.accept(flight))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  /** Saves a computed route the flight's one can replace. */
  private UUID stored() {
    UUID job = world.planned(world.request(null), world.market.a, world.market.b).id();
    return saved
        .save(world.owner, new SavedRouteCreateRequest(new RouteBase(job, 0), "Stored", null, null))
        .id();
  }

  private UUID save(@NotNull SavedRouteService service, @NotNull MemberFlight flight) {
    return service
        .save(
            world.owner,
            new SavedRouteCreateRequest(FlightWorld.baseOf(flight), "Flown", null, null))
        .id();
  }

  private void replace(
      @NotNull SavedRouteService service, @NotNull UUID route, @NotNull MemberFlight flight) {
    service.replaceContent(
        world.owner, route, new SavedRouteContentRequest(FlightWorld.baseOf(flight), 0L, null));
  }

  private UUID add(@NotNull UnitRouteService service, @NotNull MemberFlight flight) {
    return signedIn(() ->
            service.add(
                world.owner,
                new UnitRouteCreateRequest(
                    unit, FlightWorld.baseOf(flight), null, "Flown", null, null)))
        .id();
  }

  private void replaceUnit(
      @NotNull UnitRouteService service, @NotNull UUID route, @NotNull MemberFlight flight) {
    signedIn(() ->
        service.replaceContent(
            world.owner,
            route,
            new SavedRouteContentRequest(FlightWorld.baseOf(flight), 0L, null)));
  }

  private <T> T signedIn(@NotNull Supplier<T> call) {
    return MissionFlightWorld.as(world.owner, call);
  }

  private void pay(@NotNull String ore, @NotNull String gas) {
    world.market.sellAt(world.market.c, world.market.ore, ore);
    world.market.sellAt(world.market.c, world.market.gas, gas);
  }

  private long count(@NotNull String table) {
    Long rows = jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    return rows == null ? 0 : rows;
  }

  private UUID unitOf(@NotNull UUID member) {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    UUID id =
        committed.orgUnit(
            OrgUnitFixtures.persistedSquadron(
                    context.getBean(SquadronRepository.class), "Flown " + tag, "F" + tag, null)
                .getId());
    User account = context.getBean(UserRepository.class).findById(member).orElseThrow();
    OrgUnitFixtures.persistedMembership(
        context.getBean(OrgUnitMembershipRepository.class), account, id);
    return id;
  }

  private static void notPlannable(@NotNull ThrowingCallable call) {
    refused(TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_NOT_PLANNABLE, call);
  }

  private static void notUsable(@NotNull ThrowingCallable call) {
    refused(TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, call);
  }

  private static void refused(@NotNull TradeRouteProblemCode code, @NotNull ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> assertThat(problem.getProblemCode()).isEqualTo(code));
  }
}
