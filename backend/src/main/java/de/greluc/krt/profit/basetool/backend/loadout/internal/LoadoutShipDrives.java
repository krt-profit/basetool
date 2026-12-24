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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrives;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tells the travel model the quantum drive of hangar ships' active loadouts (REQ-LOADOUT-044). */
@Component
@RequiredArgsConstructor
class LoadoutShipDrives implements StoredShipDrives {

  private final OutfitResolver outfits;

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public Map<UUID, StoredShipDrive> activeDrivesOf(@NotNull Collection<UUID> shipIds) {
    Map<UUID, LoadoutChoice> choices =
        shipIds.stream()
            .distinct()
            .collect(
                Collectors.toUnmodifiableMap(Function.identity(), _ -> new LoadoutChoice.Active()));
    Map<UUID, StoredShipDrive> drives = new HashMap<>();
    for (ResolvedOutfit outfit : outfits.resolve(choices, DriveSlot::isDrive)) {
      StoredShipDrive drive = DriveSlot.driveOf(outfit);
      if (drive != null) {
        drives.put(outfit.ship().shipId(), drive);
      }
    }
    return Map.copyOf(drives);
  }
}
