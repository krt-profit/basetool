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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.Nullable;

/**
 * Moves an entry with everything below it to another slot (REQ-LOADOUT-018).
 *
 * @param equipmentVersion the counter of slots and paint the page last read
 * @param from the slot of the entry
 * @param to the slot it moves to
 * @param replace whether the member confirmed that the entries at the target go
 */
@DtoMirror
public record LoadoutMoveRequest(
    @Nullable Long equipmentVersion, @Nullable String from, @Nullable String to, boolean replace) {}
