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

package de.greluc.krt.profit.basetool.backend.mission.api;

import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A mission unit with the ship it flies, as the crew board shows it to a peer (REQ-SEC-040).
 *
 * @param id the unit
 * @param name its name
 * @param shipTypeId the type of its ship, or {@code null} without a ship
 * @param hangarShipId the assigned hangar ship, or {@code null} when only a type is set
 * @param owner the hangar ship's owner as a peer sees them, or {@code null} without one
 * @param ownerOnRoster whether that owner is a registered participant of the mission
 * @param ownShip whether the hangar ship is the caller's own
 * @param aboard whether the caller flies the unit, by the rule of {@link MissionPart#unitIds()}
 */
public record RouteUnit(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable UUID shipTypeId,
    @Nullable UUID hangarShipId,
    @Nullable UserReferenceDto owner,
    boolean ownerOnRoster,
    boolean ownShip,
    boolean aboard) {}
