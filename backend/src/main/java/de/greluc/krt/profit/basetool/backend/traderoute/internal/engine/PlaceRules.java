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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** The place filters of a request (REQ-TRADE-023). */
@RequiredArgsConstructor
public final class PlaceRules {

  private final @NotNull RoutePlaceFilters places;

  /**
   * Finds the filters a terminal fails.
   *
   * @param terminal the terminal
   * @return the filters, none when the terminal passes
   */
  @NotNull
  public Set<StopViolation> brokenBy(@NotNull RouteTerminal terminal) {
    Set<StopViolation> broken = EnumSet.noneOf(StopViolation.class);
    note(broken, StopViolation.STAR_SYSTEM, isInSystem(terminal));
    note(
        broken,
        StopViolation.LOCATION_KIND,
        places.locationKinds().contains(terminal.locationKind()));
    note(
        broken,
        StopViolation.LOADING_MODE,
        !Collections.disjoint(places.loadingModes(), terminal.loadingModes()));
    note(broken, StopViolation.REFUELLING, !places.refuellingOnly() || terminal.refuelling());
    note(
        broken,
        StopViolation.ARMISTICE,
        !places.armisticeOnly() || Boolean.TRUE.equals(terminal.armistice()));
    note(broken, StopViolation.MONITORING, isMonitoredAsAsked(terminal));
    return broken;
  }

  private static void note(
      @NotNull Set<StopViolation> broken, @NotNull StopViolation filter, boolean passes) {
    if (!passes) {
      broken.add(filter);
    }
  }

  private boolean isInSystem(@NotNull RouteTerminal terminal) {
    return places.starSystemIds().isEmpty()
        || (terminal.starSystemId() != null
            && places.starSystemIds().contains(terminal.starSystemId()));
  }

  private boolean isMonitoredAsAsked(@NotNull RouteTerminal terminal) {
    return switch (places.monitoring()) {
      case ANY -> true;
      case MONITORED -> Boolean.TRUE.equals(terminal.monitored());
      case UNMONITORED -> Boolean.FALSE.equals(terminal.monitored());
    };
  }
}
