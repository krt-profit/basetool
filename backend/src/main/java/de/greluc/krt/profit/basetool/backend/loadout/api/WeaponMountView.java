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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a top mount says about who fires it with everything below it (REQ-LOADOUT-010).
 *
 * @param pointDefence whether it holds point defence, always a group of its own
 * @param assignable whether the member can say who fires it
 * @param assignment who fires it where the member said so and it counts, or {@code null} for the
 *     preset
 * @param firedBy who fires it: the assignment that counts, or the preset (REQ-LCALC-006)
 */
public record WeaponMountView(
    boolean pointDefence,
    boolean assignable,
    @Nullable WeaponAssignment assignment,
    @NotNull WeaponAssignment firedBy) {}
