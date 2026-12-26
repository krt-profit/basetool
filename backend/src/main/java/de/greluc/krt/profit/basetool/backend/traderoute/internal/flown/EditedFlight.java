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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What of a flight tells whether an edit's result still fits it (REQ-TRADE-146).
 *
 * @param flightId the flight
 * @param routeCounter the counter of its stops, its plan and its marks as the edit found it
 * @param openStop its first stop that was not done then
 * @param jobs its loading jobs as the edit found them
 * @param block the building block that computes the edit
 * @param byRole whether the member may write to the flight by a role alone
 * @param device the kind of device the edit is made on, or {@code null} without one
 */
public record EditedFlight(
    @NotNull UUID flightId,
    long routeCounter,
    int openStop,
    @NotNull @Unmodifiable List<FlownTrade> jobs,
    @NotNull RouteJobKind block,
    boolean byRole,
    @Nullable FlightDevice device) {

  /** Copies the loading jobs. */
  public EditedFlight {
    jobs = List.copyOf(jobs);
  }

  /**
   * Notes the flight an edit starts from.
   *
   * @param base the flight
   * @param block the building block that computes the edit
   * @return what is compared later
   */
  @NotNull
  public static EditedFlight of(@NotNull FlightBase base, @NotNull RouteJobKind block) {
    return new EditedFlight(
        base.flightId(),
        base.routeCounter(),
        base.state().position().openStop(),
        base.state().jobs(),
        block,
        base.byRole(),
        base.device());
  }
}
