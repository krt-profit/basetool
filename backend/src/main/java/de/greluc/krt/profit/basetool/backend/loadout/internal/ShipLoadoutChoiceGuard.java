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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoiceGuard;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Checks a choice under the lock every write of a ship's loadouts takes. */
@Component
@RequiredArgsConstructor
class ShipLoadoutChoiceGuard implements LoadoutChoiceGuard {

  private final LoadoutShips ships;
  private final LoadoutRepository loadouts;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockForChoice(
      @NotNull UUID memberId, @NotNull UUID shipId, @Nullable UUID loadoutId) {
    ships.lockCarrying(memberId, shipId);
    if (loadoutId != null && !loadouts.existsByIdAndShipId(loadoutId, shipId)) {
      throw new NotFoundException(LoadoutService.LOADOUT_NOT_FOUND);
    }
  }
}
