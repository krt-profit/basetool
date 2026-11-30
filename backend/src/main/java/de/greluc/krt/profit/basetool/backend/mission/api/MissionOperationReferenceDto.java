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

/**
 * The operation a mission belongs to, as every reader of the mission sees it: its id and name, and
 * nothing else of the operation (REQ-MISSION-034). The operation module projects it in one
 * statement per page, and the OpenAPI document describes it with the {@code OperationReferenceDto}
 * schema.
 *
 * @param id the operation
 * @param name the operation's name
 */
public record MissionOperationReferenceDto(@NotNull UUID id, @NotNull String name) {}
