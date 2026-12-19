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

package de.greluc.krt.profit.basetool.backend.inventory.api;

import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Tells the missions that Lager rows earmarked to them are gone, so each mission page refreshes
 * the stock it shows (REQ-PATCH-012); implemented by the mission module.
 */
public interface MissionEarmarkLoss {

  /**
   * Refreshes the given missions' earmarked stock once the current transaction commits.
   *
   * @param missionIds the missions whose earmarks were removed
   */
  void earmarksRemoved(@NotNull Collection<UUID> missionIds);
}
