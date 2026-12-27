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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code RouteShipDrive}: the quantum drive a ship of a route flies
 * with, with its own values, so that a copy of the route keeps a crafted drive.
 *
 * @param itemId the drive's item, or {@code null} when the catalogue names none
 * @param source where the drive comes from
 * @param crafted whether crafting changed its speed
 * @param estimates why the values are an estimate, empty when they are the drive's own
 * @param values the values the flight times follow from
 * @param gameVersion the game version of the drive data, or {@code null} when nothing states it
 */
@DtoMirror
public record RouteShipDrive(
    UUID itemId,
    @BackendEnumAsString String source,
    boolean crafted,
    Set<String> estimates,
    QuantumDrive values,
    String gameVersion) {}
