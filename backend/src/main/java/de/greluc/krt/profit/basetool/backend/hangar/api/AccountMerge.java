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
 * The two accounts of the account merge (REQ-SEC-046) a ship of the source leaves its missions in.
 * The merge moves the source's mission-unit responsibilities onto the target only after the
 * hangar's part, so a gap notice that would name the source belongs to the target (REQ-HANGAR-041).
 *
 * @param source the account being emptied
 * @param target the account being kept
 */
public record AccountMerge(@NotNull UUID source, @NotNull UUID target) {}
