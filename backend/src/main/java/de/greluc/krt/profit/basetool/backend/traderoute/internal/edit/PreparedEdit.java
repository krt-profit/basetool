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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ResolvedRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A checked edit. In a flight, request and inputs are those of the rest of its route; the shown
 * values are those of the whole route.
 *
 * @param request the working request on the current data, scoped to the edit's stops
 * @param inputs what the edit changes
 * @param flight the flight it edits, or {@code null} outside a flight
 * @param basedOn what counts in the route it starts from
 */
record PreparedEdit(
    @NotNull ResolvedRequest request,
    @NotNull EditInputs inputs,
    @Nullable FlightEdit flight,
    @NotNull MemberHoldings basedOn) {

  /** Keeps on what a flight is edited. */
  @NotNull
  PreparedEdit on(@Nullable FlightDevice device) {
    return flight == null || device == null
        ? this
        : new PreparedEdit(
            request,
            inputs,
            new FlightEdit(flight.base().withDevice(device), flight.cut(), flight.whole()),
            basedOn);
  }

  @NotNull
  StopSequence sequence() {
    return new StopSequence(inputs.terminalIds(), request.query().roundTrip());
  }

  /** Returns the landing before the appended stop, from which on the cargo is planned anew. */
  int formerLastStop() {
    return Math.max(0, Objects.requireNonNull(inputs.position()) - 1);
  }

  /** Lists the forced terminals that count and are not on the route yet (REQ-TRADE-061). */
  @NotNull
  Set<UUID> missingForced() {
    Set<UUID> missing = new HashSet<>(request.forced());
    inputs.terminalIds().forEach(missing::remove);
    missing.removeAll(request.query().excludedTerminalIds());
    return missing;
  }

  /** Returns the working request as the member sees it. */
  @NotNull
  RouteRequest shownRequest() {
    return flight == null
        ? request.request()
        : flight.whole().request().withAvoided(request.request().avoided());
  }

  /** Returns what the route counts with for each ship. */
  @NotNull
  @Unmodifiable
  List<RouteJobShip> shownShips() {
    return flight == null ? request.ships() : flight.base().state().ships();
  }

  /** Returns the stops the member sent. */
  @NotNull
  @Unmodifiable
  List<EditedStop> shownStops() {
    return flight == null ? inputs.stops() : flight.whole().stops();
  }

  /** Returns the cargo before the edit. */
  @NotNull
  @Unmodifiable
  List<PlannedTrade> shownPlanned() {
    if (flight == null) {
      return inputs.planned();
    }
    FlightState state = flight.base().state();
    return inputs.mode() == RouteCargoMode.KEEP
        ? state.lastFullPlan()
        : PlannedTrade.of(state.route());
  }

  /** Turns a computed route into the whole one. */
  @NotNull
  TradeRoute shown(@NotNull TradeRoute computed) {
    return flight == null
        ? computed
        : flight.cut().whole(computed, flight.whole().request().roundTrip());
  }

  /** Turns a landing the engine plans into the stop the member sees. */
  int shownStop(int landing) {
    return flight == null ? landing : flight.cut().stopOf(landing);
  }

  /** Lists as what a shown trade can appear in the part the engine plans. */
  @NotNull
  Stream<PlannedTrade> computed(@NotNull PlannedTrade shown) {
    return flight == null ? Stream.of(shown) : flight.cut().inRest(shown);
  }

  /** Whether a search has to leave out the return, which is added to what it finds. */
  boolean returnsApart() {
    return flight != null && flight.cut().returnsApart(flight.whole());
  }

  /**
   * Names everything the result depends on beside the request.
   *
   * @return a public record
   */
  @NotNull
  Record fingerprint() {
    return flight == null ? inputs : flight.inputs(inputs);
  }

  /**
   * Whether a position is that of an appended stop.
   *
   * @param position the position of the new stop
   * @param stops the stops without it
   * @param end the asked end terminal, or {@code null}
   * @return {@code true} behind the last stop, or right before it when it is the end terminal
   */
  static boolean isAppend(int position, @NotNull List<UUID> stops, @Nullable UUID end) {
    boolean ended = !stops.isEmpty() && stops.getLast().equals(end);
    return position == (ended ? stops.size() - 1 : stops.size());
  }
}
