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

import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrives;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Tells the travel model that a hangar ship, which has no loadout, flies as its type leaves it. */
@Component
class HangarShipDrives implements StoredShipDrives {

  @NotNull
  @Override
  public Map<UUID, StoredShipDrive> activeDrivesOf(@NotNull Collection<UUID> shipIds) {
    return Map.of();
  }
}
