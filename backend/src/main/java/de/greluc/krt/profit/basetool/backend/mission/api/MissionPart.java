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

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a member has to do with a mission's units, whatever roles they hold.
 *
 * @param leads whether the member owns or co-manages the mission
 * @param unitIds the units the member flies: the ones they are responsible for, the ones that name
 *     nobody and fly the member's ship, and the ones of their crews
 */
public record MissionPart(boolean leads, @NotNull @Unmodifiable Set<UUID> unitIds) {

  /** Copies the set. */
  public MissionPart {
    unitIds = Set.copyOf(unitIds);
  }
}
