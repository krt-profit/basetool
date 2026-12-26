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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A flight an edit starts from (REQ-TRADE-145).
 *
 * @param flightId the flight
 * @param routeCounter the counter of its stops, its plan and its marks
 * @param dataVersion the data its plan was computed on
 * @param state how the flight stands
 * @param byRole whether the member may write to it by a role alone, which only a request can tell
 * @param device the kind of device it is edited on, or {@code null} without one
 * @param concealed the positions of the ships whose drive the member may not see (REQ-TRADE-104)
 */
public record FlightBase(
    @NotNull UUID flightId,
    long routeCounter,
    @NotNull String dataVersion,
    @NotNull FlightState state,
    boolean byRole,
    @Nullable FlightDevice device,
    @NotNull @Unmodifiable Set<Integer> concealed) {

  /** Copies the positions. */
  public FlightBase {
    concealed = Set.copyOf(concealed);
  }

  /**
   * Keeps how the member came to write to it.
   *
   * @param role whether a role alone allows it
   * @return the same flight
   */
  @NotNull
  public FlightBase withByRole(boolean role) {
    return new FlightBase(flightId, routeCounter, dataVersion, state, role, device, concealed);
  }

  /**
   * Keeps what the member may not see of its ships.
   *
   * @param positions the ships whose drive is concealed
   * @return the same flight
   */
  @NotNull
  public FlightBase withConcealed(@NotNull Set<Integer> positions) {
    return new FlightBase(flightId, routeCounter, dataVersion, state, byRole, device, positions);
  }

  /**
   * Keeps on what the member edits it.
   *
   * @param on the kind of device, or {@code null} without one
   * @return the same flight
   */
  @NotNull
  public FlightBase withDevice(@Nullable FlightDevice on) {
    return new FlightBase(flightId, routeCounter, dataVersion, state, byRole, on, concealed);
  }
}
