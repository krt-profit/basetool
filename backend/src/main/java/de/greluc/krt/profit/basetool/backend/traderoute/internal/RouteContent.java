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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopSequenceText;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a stored route consists of: the request, the snapshot of the route and, copied out of it,
 * what a list shows (REQ-TRADE-080). The member's marks and the comparison with an earlier state
 * belong to the planner and are left out. The route is marked as an estimate only as far as the
 * ships tell a reason, whoever reads it (REQ-TRADE-104).
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RouteContent {

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private RouteRequest request;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<RouteJobShip> ships;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private TradeRoute route;

  @Column(name = "data_version", nullable = false)
  private String dataVersion;

  @Column(nullable = false)
  private String title;

  @Column(name = "stop_count", nullable = false)
  private int stopCount;

  @Column(name = "ship_count", nullable = false)
  private int shipCount;

  @Column(nullable = false)
  private BigDecimal profit;

  @Nullable private Double seconds;

  @Column(name = "profit_per_hour")
  @Nullable
  private BigDecimal profitPerHour;

  @Column(name = "cautious_profit", nullable = false)
  private BigDecimal cautiousProfit;

  @Column(name = "cautious_profit_per_hour")
  @Nullable
  private BigDecimal cautiousProfitPerHour;

  /**
   * Takes over a computed route.
   *
   * @param request the request it answers
   * @param ships what it counts with for each ship
   * @param route the route
   * @param dataVersion the data it was computed on
   */
  public RouteContent(
      @NotNull RouteRequest request,
      @NotNull List<RouteJobShip> ships,
      @NotNull TradeRoute route,
      @NotNull String dataVersion) {
    this.request = request;
    this.ships = List.copyOf(ships);
    this.route = route.toldWith(this.ships).withMarks(List.of()).withChange(null);
    this.dataVersion = dataVersion;
    this.title = route.title();
    this.stopCount = route.ownStops().size();
    this.shipCount = ships.size();
    this.profit = route.profit();
    this.seconds = route.seconds();
    this.profitPerHour = route.profitPerHour();
    this.cautiousProfit = route.cautious().profit();
    this.cautiousProfitPerHour = route.cautious().profitPerHour();
  }

  /**
   * Tells which of the member's own things its figures come from.
   *
   * @return what counts in it
   */
  @NotNull
  public MemberHoldings holdings() {
    return MemberHoldings.of(request, ships);
  }

  /**
   * Copies the content for others than its member: every ship travels as its type with the values
   * the snapshot counts with and without its starting capital, and nothing leads to a hangar ship
   * or a loadout (REQ-TRADE-087).
   *
   * @return the copy
   */
  @NotNull
  public RouteContent withoutMemberShips() {
    return new RouteContent(
        withEntries((entry, ship) -> entry.frozen(ship.shipTypeId(), ship.values())),
        ships.stream().map(RouteJobShip::asType).toList(),
        route,
        dataVersion);
  }

  /**
   * Copies the content for a fleet of a mission: every hangar ship travels as its type with the
   * values the snapshot counts with. What each ship starts with and keeps free stays, for a mission
   * manager sets it per fleet entry (REQ-TRADE-099).
   *
   * @return the copy
   */
  @NotNull
  public RouteContent withoutHangarShips() {
    return new RouteContent(
        withEntries((entry, ship) -> entry.hangarShipId() == null ? entry : frozen(entry, ship)),
        hangarShipsAsTypes(),
        route,
        dataVersion);
  }

  /**
   * Reads the request with every ship as its type with the values the snapshot counts with, so that
   * planning it anew counts with the same ships. What each ship starts with and keeps free stays.
   *
   * @return the request
   */
  @NotNull
  public RouteRequest frozenRequest() {
    return withEntries(RouteContent::frozen);
  }

  @NotNull
  private static RouteShipEntry frozen(@NotNull RouteShipEntry entry, @NotNull RouteJobShip ship) {
    return entry
        .frozen(ship.shipTypeId(), ship.values())
        .withStartingCapital(entry.startingCapital());
  }

  @NotNull
  private RouteRequest withEntries(
      @NotNull BiFunction<RouteShipEntry, RouteJobShip, RouteShipEntry> change) {
    List<RouteShipEntry> entries = new ArrayList<>();
    int position = 0;
    for (RouteShipEntry entry : request.ships()) {
      entries.add(change.apply(entry, ships.get(position)));
      position += entry.ships();
    }
    return request.withShips(List.copyOf(entries));
  }

  /**
   * Copies the content for somebody who may keep the loadouts of their own hangar ships only: the
   * types with explicit values are copies of other ships and tell nothing of a loadout
   * (REQ-TRADE-104).
   *
   * @return the copy
   */
  @NotNull
  public RouteContent withoutForeignLoadouts() {
    return new RouteContent(
        request.withShips(
            request.ships().stream().map(RouteShipEntry::withoutForeignLoadout).toList()),
        ships.stream().map(ship -> ship.hangarShipId() == null ? ship.asType() : ship).toList(),
        route,
        dataVersion);
  }

  /**
   * Copies the content for a mission without a fleet: as {@link #withoutHangarShips()}, and the
   * starting capital stays with the member who set it (REQ-TRADE-097). The planned amounts stay.
   *
   * @return the copy
   */
  @NotNull
  public RouteContent withoutFleet() {
    RouteContent copy = withoutHangarShips();
    List<RouteShipEntry> entries =
        copy.request.ships().stream().map(entry -> entry.withStartingCapital(null)).toList();
    return new RouteContent(copy.request.withShips(entries), copy.ships, route, dataVersion);
  }

  /**
   * Copies the content with other stop times in its request.
   *
   * @param stopTimes the stop times, or {@code null} for those of whoever computes it
   * @return the copy
   */
  @NotNull
  public RouteContent withStopTimes(@Nullable RouteStopTimes stopTimes) {
    return new RouteContent(request.withStopTimes(stopTimes), ships, route, dataVersion);
  }

  @NotNull
  private List<RouteJobShip> hangarShipsAsTypes() {
    return ships.stream()
        .map(ship -> ship.hangarShipId() == null ? ship.withLoadout(null) : ship.asType())
        .toList();
  }

  /**
   * Names the route for the audit log: its stops, never what the member calls it (REQ-TRADE-171).
   *
   * @return the stop sequence
   */
  @NotNull
  public String auditLabel() {
    return StopSequenceText.of(
        route.stops().stream().map(TradeRouteStop::terminalName).toList(),
        StopSequenceText.AUDIT_LABEL_BUDGET);
  }
}
