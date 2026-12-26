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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.kernel.RequestSets;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Where the stops of a route may lie (REQ-TRADE-023). A value left out means a fresh form's.
 *
 * @param starSystemIds the star systems stops may lie in; empty for all
 * @param locationKinds the kinds of place, all when left out
 * @param loadingModes the loading modes a stop must offer one of, all when left out
 * @param refuellingOnly whether only stops with refuelling count
 * @param armisticeOnly whether only stops in armistice zones count
 * @param monitoring which stops count by their monitoring
 */
public record RoutePlaceFilters(
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> starSystemIds,
    @Unmodifiable @NotEmpty Set<@NotNull LocationKind> locationKinds,
    @Unmodifiable @NotEmpty Set<@NotNull LoadingMode> loadingModes,
    boolean refuellingOnly,
    boolean armisticeOnly,
    MonitoringFilter monitoring) {

  private static final Set<LocationKind> ALL_KINDS = Set.of(LocationKind.values());
  private static final Set<LoadingMode> ALL_MODES = Set.of(LoadingMode.values());

  /** The filters of a fresh form: every place. */
  public static final RoutePlaceFilters DEFAULT =
      new RoutePlaceFilters(Set.of(), ALL_KINDS, ALL_MODES, false, false, MonitoringFilter.ANY);

  /** Copies the lists and fills in what the request leaves out. */
  public RoutePlaceFilters {
    starSystemIds = RequestSets.copyOr(starSystemIds, Set.of());
    locationKinds = RequestSets.copyOr(locationKinds, ALL_KINDS);
    loadingModes = RequestSets.copyOr(loadingModes, ALL_MODES);
    monitoring = monitoring == null ? MonitoringFilter.ANY : monitoring;
  }
}
