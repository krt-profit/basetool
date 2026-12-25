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

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An edit put together from what the member sends and the route it starts from.
 *
 * @param request the working request, with what the edit changes in it (REQ-TRADE-063)
 * @param stops the stops
 * @param marks what the member found sold out or unwanted on them
 * @param removed the terminals the member took off the route and did not ask for again
 * @param base the route the edit starts from, or {@code null} without one
 * @param flight the flight whose route that is, or {@code null} outside a flight
 * @param basedOn what counts in the route the edit starts from
 */
record EditDraft(
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<EditedStop> stops,
    @NotNull @Unmodifiable List<RouteMark> marks,
    @NotNull @Unmodifiable Set<UUID> removed,
    @Nullable TradeRoute base,
    @With @Nullable FlightBase flight,
    @With @NotNull MemberHoldings basedOn) {

  /** Copies the lists. */
  EditDraft {
    stops = List.copyOf(stops);
    marks = List.copyOf(marks);
    removed = Set.copyOf(removed);
  }

  /**
   * Puts an edit together that needs no base.
   *
   * @param edit what the member sends
   * @return the draft
   */
  @NotNull
  static EditDraft without(@NotNull RouteEdit edit) {
    List<EditedStop> stops =
        Objects.requireNonNull(edit.stops()).stream()
            .map(stop ->
                new EditedStop(stop.terminalId(), Boolean.TRUE.equals(stop.pinned()), false))
            .toList();
    RouteRequest request = Objects.requireNonNull(edit.request());
    return new EditDraft(
        request,
        stops,
        givenMarks(edit, stops),
        staysOff(Objects.requireNonNullElse(edit.removedTerminalIds(), Set.of()), request, stops),
        null,
        null,
        MemberHoldings.NONE);
  }

  /**
   * Puts an edit of a route together.
   *
   * @param edit what the member sends
   * @param request the working request of the route
   * @param base the route
   * @return the draft
   */
  @NotNull
  static EditDraft of(
      @NotNull RouteEdit edit, @NotNull RouteRequest request, @NotNull TradeRoute base) {
    Map<UUID, TradeRouteStop> before =
        base.ownStops().stream()
            .collect(Collectors.toMap(TradeRouteStop::terminalId, Function.identity()));
    List<EditedStop> stops =
        edit.stops() == null
            ? base.ownStops().stream()
                .map(stop -> new EditedStop(stop.terminalId(), stop.pinned(), stop.inserted()))
                .toList()
            : edit.stops().stream()
                .map(stop -> changed(stop, before.get(stop.terminalId())))
                .toList();
    List<RouteMark> marks =
        edit.marks() == null
            ? base.marks().stream().filter(mark -> isOn(stops, mark)).toList()
            : givenMarks(edit, stops);
    RouteRequest changed =
        afterEdit(edit.request() == null ? request : edit.request(), before.keySet(), stops);
    Set<UUID> removed =
        new HashSet<>(
            Objects.requireNonNullElse(edit.removedTerminalIds(), base.removedTerminalIds()));
    removed.addAll(before.keySet());
    return new EditDraft(
        changed, stops, marks, staysOff(removed, changed, stops), base, null, MemberHoldings.NONE);
  }

  /** Puts the same edit on other stops under another request. */
  @NotNull
  EditDraft on(@NotNull RouteRequest other, @NotNull List<EditedStop> others) {
    return new EditDraft(other, others, marks, removed, base, flight, basedOn);
  }

  /** Leaves out what is a stop again or what the request names. */
  @NotNull
  private static Set<UUID> staysOff(
      @NotNull Set<UUID> removed, @NotNull RouteRequest request, @NotNull List<EditedStop> stops) {
    Set<UUID> off = new HashSet<>(removed);
    stops.stream().map(EditedStop::terminalId).forEach(off::remove);
    off.removeAll(request.forcedTerminalIds());
    off.remove(request.startTerminalId());
    off.remove(request.endTerminalId());
    return off;
  }

  @NotNull
  private static EditedStop changed(@NotNull RouteEditStop stop, @Nullable TradeRouteStop before) {
    boolean pinned = before == null || before.pinned();
    return new EditedStop(
        stop.terminalId(),
        stop.pinned() == null ? pinned : stop.pinned(),
        before == null || before.inserted());
  }

  @NotNull
  private static List<RouteMark> givenMarks(
      @NotNull RouteEdit edit, @NotNull List<EditedStop> stops) {
    List<RouteMark> marks = edit.marks() == null ? List.of() : edit.marks();
    if (!marks.stream().allMatch(mark -> isOn(stops, mark))) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_MARK_INVALID, "error.traderoute.edit.mark");
    }
    return marks;
  }

  private static boolean isOn(@NotNull List<EditedStop> stops, @NotNull RouteMark mark) {
    return stops.stream().anyMatch(stop -> stop.terminalId().equals(mark.terminalId()));
  }

  /**
   * Lets the edit beat the request: what was removed is no longer asked for, nor what came in
   * excluded.
   */
  @NotNull
  private static RouteRequest afterEdit(
      @NotNull RouteRequest request, @NotNull Set<UUID> before, @NotNull List<EditedStop> after) {
    Set<UUID> now = after.stream().map(EditedStop::terminalId).collect(Collectors.toSet());
    Predicate<UUID> removed = terminal -> before.contains(terminal) && !now.contains(terminal);
    Predicate<UUID> cameIn = terminal -> now.contains(terminal) && !before.contains(terminal);
    return request
        .withStartTerminalId(unless(removed, request.startTerminalId()))
        .withEndTerminalId(unless(removed, request.endTerminalId()))
        .withForcedTerminalIds(minus(request.forcedTerminalIds(), removed))
        .withExcludedTerminalIds(minus(request.excludedTerminalIds(), cameIn));
  }

  @Nullable
  private static UUID unless(@NotNull Predicate<UUID> gone, @Nullable UUID terminal) {
    return terminal == null || gone.test(terminal) ? null : terminal;
  }

  @NotNull
  private static Set<UUID> minus(@NotNull Set<UUID> terminals, @NotNull Predicate<UUID> gone) {
    return terminals.stream().filter(gone.negate()).collect(Collectors.toSet());
  }
}
