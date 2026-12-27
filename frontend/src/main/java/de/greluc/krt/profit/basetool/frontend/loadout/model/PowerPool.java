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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One power pool of a ship (REQ-P4K-119).
 *
 * @param slot the pool's place in the ship's list, counted from zero; a place the ship leaves empty
 *     has no pool
 * @param kind how the pool is sized
 * @param itemType the type of the items the pool feeds, e.g. {@code WeaponGun}
 * @param poolSize the power segments of a fixed pool, or {@code null} for a dynamic one
 * @param maxItemCount the most items a dynamic pool feeds, negative for no limit, or {@code null}
 *     for a fixed one
 */
@DtoMirror
public record PowerPool(
    int slot,
    @BackendEnumAsString @NotNull String kind,
    @NotNull String itemType,
    @Nullable Integer poolSize,
    @Nullable Integer maxItemCount) {}
