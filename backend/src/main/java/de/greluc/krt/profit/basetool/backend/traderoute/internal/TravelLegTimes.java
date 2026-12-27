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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.LegTimes;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * The flight times of the travel model.
 *
 * @param geometry the distances of one data version
 * @param conditions the ships and what they avoid
 */
public record TravelLegTimes(@NotNull TravelGeometry geometry, @NotNull TravelConditions conditions)
    implements LegTimes {

  /**
   * Prepares the flight times of a request.
   *
   * @param request the checked request
   * @return its flight times
   */
  @NotNull
  public static TravelLegTimes of(@NotNull ResolvedRequest request) {
    return new TravelLegTimes(request.data().geometry(), request.travel());
  }

  @Override
  public double seconds(@NotNull UUID from, @NotNull UUID to) {
    return switch (leg(from, to)) {
      case TravelLeg.Known known -> known.seconds() == null ? UNKNOWN : known.seconds();
      case TravelLeg.Unknown _ -> UNKNOWN;
      case TravelLeg.Unreachable _ -> UNREACHABLE;
    };
  }

  /** Describes a leg; the cargo aboard is already where the flight goes on. */
  @NotNull
  TravelLeg leg(@NotNull UUID from, @NotNull UUID to) {
    UUID start = from.equals(Underway.ABOARD) ? to : from;
    return geometry.leg(new TravelPlace.Terminal(start), new TravelPlace.Terminal(to), conditions);
  }
}
