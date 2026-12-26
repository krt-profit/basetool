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
 * Inbound JSON record for UEX Corp's <code>/orbits_distances</code> endpoint: the distance from one
 * orbit to another, which UEX serves as a string of whole gigametres.
 *
 * @param id the UEX id of the row
 * @param idOrbitOrigin the UEX id of the orbit the distance starts at
 * @param idOrbitDestination the UEX id of the orbit it ends at
 * @param distance the distance in whole Gm
 */
public record UexOrbitDistanceDto(
    @JsonProperty("id") Integer id,
    @JsonProperty("id_orbit_origin") Integer idOrbitOrigin,
    @JsonProperty("id_orbit_destination") Integer idOrbitDestination,
    @JsonProperty("distance") Integer distance) {}
