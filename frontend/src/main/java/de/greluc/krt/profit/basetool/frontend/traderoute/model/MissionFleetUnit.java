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
import de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MissionFleetUnit}: a mission unit a fleet can take.
 *
 * @param id the unit
 * @param name its name
 * @param shipTypeId the type of its ship, or {@code null} without a ship
 * @param shipTypeName the name of the type
 * @param shipTypeNameDe the German name of the type, or {@code null} without one
 * @param owner the owner of its hangar ship, or {@code null} when it flies a type only
 * @param countsAsType whether its hangar ship counts as its type
 * @param aboard whether the member owns the ship or belongs to the crew
 * @param scu the hold a route would count with
 * @param obstacle why it cannot join, or {@code null} when it can
 */
@DtoMirror
public record MissionFleetUnit(
    UUID id,
    String name,
    UUID shipTypeId,
    String shipTypeName,
    String shipTypeNameDe,
    UserReferenceDto owner,
    boolean countsAsType,
    boolean aboard,
    int scu,
    @BackendEnumAsString String obstacle) {}
