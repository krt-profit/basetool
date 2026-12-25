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
 * Frontend mirror of the backend {@code RouteShipEntry}: one entry of a request's ship list: some
 * ships of a catalogue type, or one of the member's own hangar ships (REQ-TRADE-017).
 *
 * @param shipTypeId the catalogue ship type, or {@code null} for a hangar ship
 * @param count how many ships of the type fly, each with this entry's values; {@code null} for one
 * @param hangarShipId the hangar ship, or {@code null} for a catalogue type
 * @param quantumDriveId the quantum drive to plan with, or {@code null} for the ship's own
 * @param reservedScu the SCU each ship keeps free (REQ-TRADE-018)
 * @param startingCapital the aUEC each ship starts with, or {@code null} for unlimited
 *     (REQ-TRADE-022)
 * @param loadout the loadout a hangar ship flies with, or {@code null} for the active one
 * @param values what the ship can do, for a type copied from another member's route; {@code null}
 *     for the values the catalogue or the hangar ship has (REQ-TRADE-087)
 */
@DtoMirror
public record RouteShipEntry(
    UUID shipTypeId,
    Integer count,
    UUID hangarShipId,
    UUID quantumDriveId,
    int reservedScu,
    Long startingCapital,
    RouteShipLoadout loadout,
    RouteShipValues values) {}
