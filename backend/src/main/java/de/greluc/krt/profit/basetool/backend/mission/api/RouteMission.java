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

package de.greluc.krt.profit.basetool.backend.mission.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A mission as its trade routes need it, with what the caller may do.
 *
 * @param id the mission
 * @param name its name
 * @param operationId the operation it belongs to, or {@code null}
 * @param routesVersion the counter of its route order
 * @param finished whether it is completed or cancelled
 * @param manageable whether the caller may manage the mission
 * @param loadouts whose loadouts the caller may see
 */
public record RouteMission(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable UUID operationId,
    long routesVersion,
    boolean finished,
    boolean manageable,
    @NotNull LoadoutReach loadouts) {}
