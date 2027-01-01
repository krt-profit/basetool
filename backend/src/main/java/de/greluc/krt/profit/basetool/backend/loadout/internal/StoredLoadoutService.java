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

import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadouts;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the ships of loadouts from the database. */
@Service
@RequiredArgsConstructor
class StoredLoadoutService implements StoredLoadouts {

  private final LoadoutRepository loadouts;
  private final ActiveLoadoutRepository marks;

  @NotNull
  @Override
  @Unmodifiable
  @Transactional(readOnly = true)
  public Map<UUID, UUID> shipsOf(@NotNull Set<UUID> loadoutIds, @NotNull UUID ownerId) {
    if (loadoutIds.isEmpty()) {
      return Map.of();
    }
    return loadouts.findHeadersOfOwner(loadoutIds, ownerId).stream()
        .collect(Collectors.toUnmodifiableMap(LoadoutHeader::loadoutId, LoadoutHeader::shipId));
  }

  @NotNull
  @Override
  @Unmodifiable
  @Transactional(readOnly = true)
  public Set<UUID> withActiveLoadout(@NotNull Set<UUID> shipIds, @NotNull UUID ownerId) {
    return shipIds.isEmpty() ? Set.of() : Set.copyOf(marks.findMarkedOfOwner(shipIds, ownerId));
  }

  @NotNull
  @Override
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<StoredLoadout> ofShips(@NotNull Set<UUID> shipIds, @NotNull UUID ownerId) {
    return shipIds.isEmpty() ? List.of() : List.copyOf(loadouts.findStoredOf(shipIds, ownerId));
  }
}
