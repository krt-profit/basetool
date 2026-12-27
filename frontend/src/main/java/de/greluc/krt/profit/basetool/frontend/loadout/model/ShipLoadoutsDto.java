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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The loadouts of one of the caller's hangar ships.
 *
 * @param shipId the ship
 * @param shipName the name the member gave it, or {@code null}
 * @param shipTypeName the name of its type
 * @param carriesLoadouts whether the ship's type carries loadouts; while it does not, every listed
 *     loadout is dormant and can only be read and deleted (REQ-LOADOUT-014)
 * @param active which of them is active, none or one
 * @param loadouts the ship's loadouts, oldest first
 * @param needAttention the loadouts with a stale entry, a stale paint or a flagged quality, in the
 *     order of {@code loadouts} (REQ-LOADOUT-022)
 * @param sharing which loadouts the owner shares by code (REQ-LOADOUT-037)
 * @param missions the unfinished missions the owner chose a loadout for (REQ-MISSION-040)
 */
@DtoMirror
public record ShipLoadoutsDto(
    @NotNull UUID shipId,
    @Nullable String shipName,
    @NotNull String shipTypeName,
    boolean carriesLoadouts,
    @NotNull ActiveLoadoutDto active,
    @NotNull @Unmodifiable List<LoadoutDto> loadouts,
    @NotNull @Unmodifiable List<UUID> needAttention,
    @NotNull LoadoutSharingDto sharing,
    @NotNull @Unmodifiable List<LoadoutMissionDto> missions) {

  /**
   * Copies the lists.
   *
   * @param shipId the ship
   * @param shipName the name the member gave it
   * @param shipTypeName the name of its type
   * @param carriesLoadouts whether the ship's type carries loadouts
   * @param active which of them is active
   * @param loadouts the ship's loadouts
   * @param needAttention the loadouts with a stale entry
   * @param sharing which loadouts are shared
   * @param missions the unfinished missions with a chosen loadout
   */
  public ShipLoadoutsDto {
    loadouts = List.copyOf(loadouts);
    needAttention = List.copyOf(needAttention);
    missions = List.copyOf(missions);
  }

  /**
   * Names the unfinished missions a loadout is chosen for.
   *
   * @param loadoutId the loadout
   * @return the missions' names, the earliest planned first
   */
  public @NotNull @Unmodifiable List<String> missionsOf(@NotNull UUID loadoutId) {
    return missions.stream()
        .filter(mission -> loadoutId.equals(mission.loadoutId()))
        .map(LoadoutMissionDto::missionName)
        .toList();
  }

  /**
   * Finds the running share of a loadout.
   *
   * @param loadoutId the loadout
   * @return the share, or {@code null} while it is not shared
   */
  public @Nullable LoadoutShareDto shareOf(@NotNull UUID loadoutId) {
    return sharing.shares().stream()
        .filter(share -> loadoutId.equals(share.loadoutId()))
        .findFirst()
        .orElse(null);
  }

  /**
   * Names the ship in the page's heading.
   *
   * @return the name the member gave it, or the name of its type without one
   */
  public @NotNull String shownName() {
    return shipName == null || shipName.isEmpty() ? shipTypeName : shipName;
  }
}
