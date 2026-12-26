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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.ConvoyPosition;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A stored flight with its loading jobs.
 *
 * @param flight the flight
 * @param loadings the loading jobs in no order
 */
record LoadedFlight(@NotNull Flight flight, @NotNull @Unmodifiable List<FlightLoading> loadings) {

  /** Copies the list. */
  LoadedFlight {
    loadings = List.copyOf(loadings);
  }

  /** Describes how the flight stands now. */
  @NotNull
  FlightState state() {
    return new FlightState(
        flight.getPlan().getRequest(),
        flight.getShips(),
        flight.getPlan().getRoute(),
        flight.getPlan().getFullPlan(),
        position(),
        loadings.stream().map(FlightLoading::job).toList());
  }

  @NotNull
  ConvoyPosition position() {
    return new ConvoyPosition(flight.getPositionStep());
  }

  /** Describes the flight as the base of an edit. */
  @NotNull
  FlightBase base() {
    return new FlightBase(
        flight.getId(),
        flight.getRouteCounter(),
        flight.getPlan().getDataVersion(),
        state(),
        false,
        null,
        ConcealedDrives.NONE);
  }

  @NotNull
  Optional<FlightLoading> loading(@NotNull UUID loadingId) {
    return loadings.stream().filter(loading -> loading.getId().equals(loadingId)).findFirst();
  }

  /** Lists the terminals of the whole route, a round trip's return included. */
  @NotNull
  @Unmodifiable
  List<UUID> terminals() {
    return terminalsOf(flight.getPlan());
  }

  @NotNull
  @Unmodifiable
  static List<UUID> terminalsOf(@NotNull FlightPlan plan) {
    return plan.getRoute().stops().stream().map(TradeRouteStop::terminalId).toList();
  }

  /** Whether the stops up to the open one are those of another route, so that it can stand in. */
  boolean agreesUpToHere(@NotNull List<UUID> others) {
    int fixed = Math.min(position().openStop() + 1, terminals().size());
    return others.size() >= fixed && others.subList(0, fixed).equals(terminals().subList(0, fixed));
  }
}
