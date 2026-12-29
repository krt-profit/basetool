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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerStops;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerWalk;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.MissionRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteOpened;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpened;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteOpened;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * An answer of the tool's pages that holds routes.
 *
 * @param type its type
 * @param walk how to reach its stops
 * @param <T> its type
 */
record RouteAnswer<T>(@NotNull Class<T> type, @NotNull AnswerWalk<T> walk) {

  /** Every such answer. */
  static final List<RouteAnswer<?>> EVERY =
      List.of(
          new RouteAnswer<>(RouteJob.class, AnswerStops::job),
          new RouteAnswer<>(
              SavedRouteOpened.class,
              (opened, change) -> opened.withJob(AnswerStops.job(opened.job(), change))),
          new RouteAnswer<>(
              SharedRouteOpened.class,
              (opened, change) -> opened.withJob(AnswerStops.job(opened.job(), change))),
          new RouteAnswer<>(
              UnitRouteOpened.class,
              (opened, change) -> opened.withJob(AnswerStops.job(opened.job(), change))),
          new RouteAnswer<>(
              MemberFlight.class,
              (flight, change) -> flight.withRoute(AnswerStops.route(flight.route(), change))),
          new RouteAnswer<>(
              FlightHistoryDetail.class,
              (flight, change) -> flight.withRoute(AnswerStops.route(flight.route(), change))),
          new RouteAnswer<>(
              MissionRouteDetail.class,
              (route, change) -> route.withPlan(AnswerStops.route(route.plan(), change))),
          new RouteAnswer<>(
              SavedRouteDetail.class,
              (route, change) -> route.withPlan(AnswerStops.route(route.plan(), change))),
          new RouteAnswer<>(
              UnitRouteDetail.class,
              (route, change) -> route.withPlan(AnswerStops.route(route.plan(), change))));
}
