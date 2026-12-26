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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TypeDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out what a stored route is made from: a route of a job or the one the member flies. A
 * flight's route may have to be planned anew, so it is read before the transaction that stores it,
 * which then asks {@link #requireUnchanged}.
 */
@Component
@RequiredArgsConstructor
public class SourceRoutes {

  private final JobRoutes computed;
  private final FlightRoutes flights;
  private final RouteWriteBack writeBack;
  private final TypeDrives typeDrives;

  /**
   * Reads a route as a member's or a unit's stored route keeps it, which is without the stop times
   * of a flight.
   *
   * @param source names the route
   * @param owner who asks
   * @return the request and the snapshot
   * @throws de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException when
   *     the owner has no such computed route, or no cargo can be planned for the flight's stops
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the owner flies no
   *     such flight
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the flight changed
   *     since the caller saw it
   */
  @NotNull
  public RouteContent contentOf(@NotNull RouteBase source, @NotNull JobOwner owner) {
    return source.isFlight()
        ? planOf(source, owner, flown -> flown.withStopTimes(null))
        : computed.contentOf(source, owner);
  }

  /**
   * Reads the route of a mission's flight with its stop times.
   *
   * @param source names the flight
   * @param owner who asks
   * @return the request and the snapshot
   * @throws de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException when no
   *     cargo can be planned for its stops
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the flight changed
   *     since the caller saw it
   */
  @NotNull
  public RouteContent flownContentOf(@NotNull RouteBase source, @NotNull JobOwner owner) {
    return planOf(source, owner, UnaryOperator.identity());
  }

  /**
   * Makes sure that a flight's route is still the one that was read and locks the flight until the
   * caller's transaction ends, so the caller locks its own rows first. A computed route never
   * changes.
   *
   * @param source names the route
   * @param owner who asks
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the flight changed
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void requireUnchanged(@NotNull RouteBase source, @NotNull JobOwner owner) {
    if (source.isFlight()) {
      flights.read(source, owner);
    }
  }

  /**
   * Takes the route as it stands before anything is done, and a new plan of its stops after.
   * Whoever may not see a ship's loadout gets a plan with the drive of its type, or with the one
   * chosen for the route.
   */
  @NotNull
  private RouteContent planOf(
      @NotNull RouteBase source,
      @NotNull JobOwner owner,
      @NotNull UnaryOperator<RouteContent> kept) {
    FlightBase flight = flights.read(source, owner);
    FlightState state = flight.state();
    RouteContent flown =
        kept.apply(
            new RouteContent(state.request(), state.ships(), state.route(), flight.dataVersion()));
    Set<Integer> onLoadoutDrive = withoutChosenDrive(flown, flight.concealed());
    RouteContent told =
        flight.concealed().isEmpty() ? flown : withTypeDrives(flown, onLoadoutDrive);
    return state.isUnderway() || !onLoadoutDrive.isEmpty()
        ? writeBack.planOf(told, owner)
        : writeBack.withCargo(told);
  }

  @NotNull
  private static Set<Integer> withoutChosenDrive(
      @NotNull RouteContent flown, @NotNull Set<Integer> positions) {
    List<RouteShipEntry> entries = flown.getRequest().ships();
    return positions.stream()
        .filter(position -> entries.get(position).quantumDriveId() == null)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** Freezes the ships, and lets those at some positions fly the drive of their type. */
  @NotNull
  private RouteContent withTypeDrives(
      @NotNull RouteContent flown, @NotNull Set<Integer> positions) {
    List<RouteShipEntry> entries = typeDrives.insteadOf(flown.frozenRequest().ships(), positions);
    List<RouteJobShip> ships = flown.getShips();
    return new RouteContent(
        flown.getRequest().withShips(entries),
        IntStream.range(0, ships.size())
            .mapToObj(position ->
                ships
                    .get(position)
                    .withValues(Objects.requireNonNull(entries.get(position).values())))
            .toList(),
        flown.getRoute(),
        flown.getDataVersion());
  }
}
