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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Reads the routes of several missions at once (REQ-TRADE-104). */
public interface MissionRouteOverviews {

  /**
   * Lists the routes of missions in each mission's order.
   *
   * @param missionIds missions the caller may see
   * @return the routes by mission; a mission without routes is left out, and all are while the
   *     route tool is switched off
   */
  @NotNull
  @Unmodifiable
  Map<UUID, List<MissionRouteOverview>> ofMissions(@NotNull Collection<UUID> missionIds);
}
