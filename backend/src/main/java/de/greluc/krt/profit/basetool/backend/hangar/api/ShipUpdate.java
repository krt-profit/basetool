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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import org.jetbrains.annotations.NotNull;

/**
 * The outcome of a ship update: the ship as saved and the mission units it left because the update
 * retyped it to a concept type (REQ-HANGAR-006).
 *
 * @param ship the persisted ship
 * @param detachedUnits how many mission units of unfinished missions released the ship, 0 when the
 *     update kept it flight ready
 */
public record ShipUpdate(@NotNull Ship ship, int detachedUnits) {}
