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

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Write DTO that moves an entry with everything below it to another slot (REQ-LOADOUT-018).
 *
 * @param equipmentVersion the counter of slots and paint the caller last saw; a stale one is a 409
 * @param from the slot of the entry, which the ship may no longer have
 * @param to the slot it moves to
 * @param replace whether the member confirmed that the entries at the target go
 */
public record LoadoutMoveRequest(
    @NotNull @Min(0) Long equipmentVersion,
    @NotBlank @Size(max = LoadoutLimits.MAX_SLOT_PATH) String from,
    @NotBlank @Size(max = LoadoutLimits.MAX_SLOT_PATH) String to,
    boolean replace) {}
