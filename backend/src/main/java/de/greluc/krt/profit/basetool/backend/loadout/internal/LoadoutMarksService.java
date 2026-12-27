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

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the loadout marks „Meine Schiffe" shows beside the ships of a page (REQ-LOADOUT-026). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadoutMarksService {

  /** The most ships one request asks for. */
  public static final int MAX_SHIPS = 200;

  private final LoadoutRepository loadouts;
  private final LoadoutConditions conditions;

  /**
   * Reads the marks of some ships.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipIds the ships; one the member does not hold is left out
   * @return the marks of the member's ships that have a loadout, and the number of all loadouts
   */
  public @NotNull LoadoutMarksDto of(@NotNull UUID userId, @NotNull Collection<UUID> shipIds) {
    List<ShipLoadoutMark> marks =
        shipIds.isEmpty() ? List.of() : loadouts.findMarksHeldBy(userId, shipIds);
    Set<UUID> flagged =
        conditions.ofShips(marks.stream().map(ShipLoadoutMark::shipId).toList()).stream()
            .filter(LoadoutCondition::needsAttention)
            .map(LoadoutCondition::shipId)
            .collect(Collectors.toUnmodifiableSet());
    return new LoadoutMarksDto(
        loadouts.countByOwnerId(userId),
        marks.stream().map(mark -> mark.withAttention(flagged.contains(mark.shipId()))).toList());
  }
}
