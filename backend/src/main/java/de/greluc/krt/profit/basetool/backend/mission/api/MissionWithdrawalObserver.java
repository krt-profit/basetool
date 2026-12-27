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

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Reacts to a mission that will not take place, inside the transaction that cancels or deletes it;
 * implemented by the traderoute module, whose notices about the mission's routes go stale
 * (REQ-MISSION-021). Every implementation joins the caller's transaction.
 */
@ObserverSpi
public interface MissionWithdrawalObserver {

  /**
   * A mission was cancelled or is about to be deleted; its rows are still there.
   *
   * @param missionId the mission
   */
  void missionWithdrawn(@NotNull UUID missionId);
}
