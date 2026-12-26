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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One ship of a ship type on the squadron overview.
 *
 * @param shipId the ship, by which its loadout is read apart (REQ-LOADOUT-034)
 * @param ownerName the owner's effective name, or {@code Unknown}
 * @param locationId the ship's location, or {@code null} when it has none
 * @param locationName that location's name, or {@code null}
 * @param fitted whether the ship is fitted
 * @param relocationPending whether a pending relocation locks the ship (REQ-PATCH-023)
 * @param loaner whether the row is a loaner the system keeps (REQ-HANGAR-035); its granting type is
 *     never named here
 */
public record SquadronShipDetailDto(
    @NotNull UUID shipId,
    String ownerName,
    @Nullable UUID locationId,
    @Nullable String locationName,
    boolean fitted,
    boolean relocationPending,
    boolean loaner) {}
