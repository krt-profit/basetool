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

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Answers for the missions loadouts were chosen for and hears when a chosen one is deleted
 * (REQ-MISSION-040). The module that stores the choices implements it.
 */
@ObserverSpi
public interface ChosenLoadoutObserver {

  /** The most missions one read names. */
  int MAX_MISSIONS = 100;

  /**
   * Names the unfinished missions some loadouts are chosen for, with one query and inside the
   * caller's transaction.
   *
   * @param loadoutIds the loadouts of one ship
   * @return one entry per loadout and mission, the earliest planned mission first, at most {@link
   *     #MAX_MISSIONS}
   */
  @NotNull
  @Unmodifiable
  List<LoadoutMissionDto> unfinishedMissions(@NotNull Collection<UUID> loadoutIds);

  /**
   * Picks the loadouts that an unfinished mission has chosen, with one query and inside the
   * caller's transaction.
   *
   * @param loadoutIds the loadouts
   * @return those that are chosen
   */
  @NotNull
  @Unmodifiable
  Set<UUID> chosenAmong(@NotNull Collection<UUID> loadoutIds);

  /**
   * Takes back every choice of a loadout before it is deleted, inside the caller's transaction and
   * with the ship locked.
   *
   * @param loadoutId the loadout
   * @return the number of choices taken back
   */
  int beforeLoadoutDeleted(@NotNull UUID loadoutId);
}
