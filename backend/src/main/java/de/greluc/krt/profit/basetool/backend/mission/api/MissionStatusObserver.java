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
 * Reacts to a mission that is over or opened again, inside the transaction that changes its status;
 * implemented by the traderoute module, whose mission routes are frozen while the mission is over
 * (REQ-TRADE-197). Every implementation joins the caller's transaction.
 */
@ObserverSpi
public interface MissionStatusObserver {

  /**
   * A mission was completed or cancelled, or a completed or cancelled one was opened again.
   *
   * @param missionId the mission
   */
  void finishedChanged(@NotNull UUID missionId);
}
