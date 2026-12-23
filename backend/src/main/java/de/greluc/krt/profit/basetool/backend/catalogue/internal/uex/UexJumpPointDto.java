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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.uex;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Inbound JSON record for UEX Corp's <code>/jump_points</code> endpoint: one directed tunnel
 * between two gateway orbits.
 *
 * @param id the UEX id of the edge
 * @param idStarSystemOrigin the UEX id of the system the tunnel leads from
 * @param idStarSystemDestination the UEX id of the system the tunnel leads to
 * @param idOrbitOrigin the UEX id of the gateway orbit the tunnel leads from
 * @param idOrbitDestination the UEX id of the gateway orbit the tunnel leads to
 */
public record UexJumpPointDto(
    @JsonProperty("id") Integer id,
    @JsonProperty("id_star_system_origin") Integer idStarSystemOrigin,
    @JsonProperty("id_star_system_destination") Integer idStarSystemDestination,
    @JsonProperty("id_orbit_origin") Integer idOrbitOrigin,
    @JsonProperty("id_orbit_destination") Integer idOrbitDestination) {}
