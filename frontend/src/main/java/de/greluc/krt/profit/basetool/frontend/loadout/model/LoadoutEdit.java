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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One edit of a draft.
 *
 * @param kind what it does
 * @param slot the slot's path, or {@code null} for the paint
 * @param itemId the part to mount or the paint, {@code null} for the factory paint
 * @param assignment who fires the top mount, or {@code null} for the preset
 */
public record LoadoutEdit(
    @NotNull LoadoutEditKind kind,
    @Nullable String slot,
    @Nullable UUID itemId,
    @Nullable WeaponAssignment assignment) {}
