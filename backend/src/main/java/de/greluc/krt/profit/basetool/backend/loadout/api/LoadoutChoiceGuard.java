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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Checks a member's choice among the loadouts of an own ship for another module that stores it. */
public interface LoadoutChoiceGuard {

  /**
   * Locks the ship for the caller's transaction, so the chosen loadout cannot be deleted before the
   * choice is stored.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipId the ship
   * @param loadoutId the chosen loadout, or {@code null} for none
   * @throws NotFoundException when the member has no such ship or the ship no such loadout
   * @throws LoadoutRefusedException when the ship's type carries no loadouts
   */
  void lockForChoice(@NotNull UUID memberId, @NotNull UUID shipId, @Nullable UUID loadoutId);
}
