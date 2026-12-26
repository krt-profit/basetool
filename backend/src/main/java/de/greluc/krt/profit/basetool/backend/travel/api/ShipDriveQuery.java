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

package de.greluc.krt.profit.basetool.backend.travel.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A ship whose quantum drive is asked for.
 *
 * @param shipTypeId its type
 * @param storedShipId the stored ship, or {@code null} for a ship of the catalogue
 * @param chosenDriveId the drive chosen for the journey, or {@code null} for the ship's own
 */
public record ShipDriveQuery(
    @NotNull UUID shipTypeId, @Nullable UUID storedShipId, @Nullable UUID chosenDriveId) {}
