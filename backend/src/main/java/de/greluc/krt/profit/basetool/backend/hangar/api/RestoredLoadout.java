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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A loadout that came back with its ship under a new id, and the counters it had when the ship went
 * (REQ-LOADOUT-019).
 *
 * @param formerId the id it had on the deleted ship
 * @param id its id on the restored ship
 * @param labelVersion the counter of its name and link when the ship went
 * @param equipmentVersion the counter of its slots, paint and assignments when the ship went
 * @param activeVersion the counter of the ship's active mark when the ship went
 */
public record RestoredLoadout(
    @NotNull UUID formerId,
    @NotNull UUID id,
    long labelVersion,
    long equipmentVersion,
    long activeVersion) {}
