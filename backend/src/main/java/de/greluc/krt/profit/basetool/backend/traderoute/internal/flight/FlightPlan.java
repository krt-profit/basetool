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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A route of a flight, its marks included, with the request it answers. It keeps no comparison with
 * the route it was edited from, whose figures may come from a ship this one does not name, only the
 * cargo of the last full plan.
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class FlightPlan {

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private RouteRequest request;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private TradeRoute route;

  /**
   * The cargo of the last full plan when the route was only cut from it, or {@code null} when the
   * route is that plan (REQ-TRADE-057).
   */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "full_plan")
  @Nullable
  private List<PlannedTrade> fullPlan;

  /** The data the route was planned on. */
  @Column(name = "data_version", nullable = false)
  private String dataVersion;

  /** The first stop whose trades it plans; before it the route holds only what was done. */
  @Column(name = "planned_from_stop", nullable = false)
  private int plannedFromStop;

  /**
   * Takes over a planned route.
   *
   * @param request the request it answers
   * @param route the route
   * @param dataVersion the data it was planned on
   * @param plannedFromStop the first stop whose trades it plans
   */
  FlightPlan(
      @NotNull RouteRequest request,
      @NotNull TradeRoute route,
      @NotNull String dataVersion,
      int plannedFromStop) {
    this(
        request, route.withChange(null), PlannedTrade.cutFrom(route), dataVersion, plannedFromStop);
  }

  private FlightPlan(
      @NotNull RouteRequest request,
      @NotNull TradeRoute route,
      @Nullable List<PlannedTrade> fullPlan,
      @NotNull String dataVersion,
      int plannedFromStop) {
    this.request = request;
    this.route = route;
    this.fullPlan = fullPlan;
    this.dataVersion = dataVersion;
    this.plannedFromStop = plannedFromStop;
  }

  /** Keeps everything but the request. */
  @NotNull
  FlightPlan withRequest(@NotNull RouteRequest asked) {
    return new FlightPlan(asked, route, fullPlan, dataVersion, plannedFromStop);
  }

  /** Marks the route as an estimate only as far as the ships tell a reason. */
  @NotNull
  FlightPlan toldWith(@NotNull List<RouteJobShip> ships) {
    return new FlightPlan(request, route.toldWith(ships), fullPlan, dataVersion, plannedFromStop);
  }

  /** Keeps everything but the marks. */
  @NotNull
  FlightPlan withMarks(@NotNull List<RouteMark> marks) {
    return new FlightPlan(request, route.withMarks(marks), fullPlan, dataVersion, plannedFromStop);
  }
}
