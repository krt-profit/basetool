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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a loadout hangs on, read for many loadouts at once.
 *
 * @param loadoutId the loadout
 * @param shipId its ship
 * @param ownerId the ship's owner
 * @param shipTypeId the ship's type
 * @param paintItemId the paint, or {@code null} for the factory one
 * @param equipmentVersion the counter of slots, paint and weapon assignment
 */
record LoadoutHeader(
    @NotNull UUID loadoutId,
    @NotNull UUID shipId,
    @NotNull UUID ownerId,
    @NotNull UUID shipTypeId,
    @Nullable UUID paintItemId,
    long equipmentVersion) {}
