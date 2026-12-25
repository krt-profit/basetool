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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code RouteJobShip}: what a member's own ship adds to a job's
 * answer. It is never part of the shared result (REQ-TRADE-040).
 *
 * @param shipTypeId its type
 * @param hangarShipId the member's hangar ship, or {@code null} for a catalogue type
 * @param plannedScu the hold it plans with, its whole hold less the reserve
 * @param values what the route counts with
 * @param loadout what its loadout means, or {@code null} for a catalogue type
 */
@DtoMirror
public record RouteJobShip(
    UUID shipTypeId,
    UUID hangarShipId,
    int plannedScu,
    RouteShipValues values,
    RouteJobLoadout loadout) {}
