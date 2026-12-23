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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The catalogue data the travel model computes on (REQ-TRADE-043). Equal data gives equal facts,
 * lists included.
 *
 * @param objects every starmap object, ordered by id
 * @param terminals every UEX terminal, ordered by id
 * @param orbitDistances the distances between the orbits, ordered by their two orbits
 * @param systemGraph the jump tunnels between the systems
 * @param gateways the ends of the tunnels, ordered by orbit
 */
public record TravelCatalogueFacts(
    @NotNull @Unmodifiable List<TravelObjectFacts> objects,
    @NotNull @Unmodifiable List<TravelTerminalFacts> terminals,
    @NotNull @Unmodifiable List<OrbitDistanceFacts> orbitDistances,
    @NotNull SystemGraph systemGraph,
    @NotNull @Unmodifiable List<GatewayFacts> gateways) {

  /** Copies the lists. */
  public TravelCatalogueFacts {
    objects = List.copyOf(objects);
    terminals = List.copyOf(terminals);
    orbitDistances = List.copyOf(orbitDistances);
    gateways = List.copyOf(gateways);
  }
}
