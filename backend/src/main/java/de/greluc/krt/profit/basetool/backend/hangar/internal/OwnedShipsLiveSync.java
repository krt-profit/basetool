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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.UnitOverviewLiveSync;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Announces to the units of a member's ships. */
@Component
@RequiredArgsConstructor
class OwnedShipsLiveSync implements UnitOverviewLiveSync {

  private final UnitOverviewShipRepository ships;
  private final HangarUnitLiveSync overviews;

  @Override
  @Transactional(readOnly = true)
  public void shownShipsChanged(@NotNull UUID member) {
    overviews.unitsChanged(ships.findOrgUnitIdsOwnedBy(member));
  }
}
