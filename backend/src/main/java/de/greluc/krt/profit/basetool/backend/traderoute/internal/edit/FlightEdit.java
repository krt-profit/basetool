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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An edit whose base is a flight.
 *
 * @param base the flight
 * @param cut what of the route can still change
 * @param whole the edit of the whole route
 */
record FlightEdit(@NotNull FlightBase base, @NotNull FlightCut cut, @NotNull EditDraft whole) {

  /**
   * Names the flight and all of its progress beside an edit's inputs, so that no edit of another
   * state shares its result.
   *
   * @param inputs what the edit changes
   * @return the inputs of the fingerprint
   */
  @NotNull
  Inputs inputs(@NotNull EditInputs inputs) {
    return new Inputs(
        base.flightId(),
        base.routeCounter(),
        base.state().position().step(),
        base.state().jobs(),
        inputs);
  }

  /**
   * What the result of an edit in flight depends on beside the request.
   *
   * @param flightId the flight
   * @param routeCounter the counter of its route
   * @param step its position
   * @param jobs its loading jobs
   * @param edit what the edit changes
   */
  public record Inputs(
      @NotNull UUID flightId,
      long routeCounter,
      int step,
      @NotNull @Unmodifiable List<FlownTrade> jobs,
      @NotNull EditInputs edit) {

    /** Copies the list. */
    public Inputs {
      jobs = List.copyOf(jobs);
    }
  }
}
