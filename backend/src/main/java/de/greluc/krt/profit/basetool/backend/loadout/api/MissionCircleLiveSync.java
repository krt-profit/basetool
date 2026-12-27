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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Tells the circles of missions that a loadout they read changed (REQ-LOADOUT-048). The mission
 * module implements it.
 */
public interface MissionCircleLiveSync {

  /**
   * Announces the change to the open missions that carry a ship of the member, once the current
   * transaction has committed.
   *
   * @param member the owner of the loadout
   */
  void loadoutChanged(@NotNull UUID member);
}
