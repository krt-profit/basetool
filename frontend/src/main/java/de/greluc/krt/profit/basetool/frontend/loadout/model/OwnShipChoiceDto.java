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
 * What the reader chose for an own ship in a mission and may choose (REQ-MISSION-040).
 *
 * @param loadoutId the chosen loadout, or {@code null} while the active one counts
 * @param choiceVersion the counter the next choice echoes
 * @param loadouts the ship's loadouts, oldest first
 */
@DtoMirror
public record OwnShipChoiceDto(
    @Nullable UUID loadoutId,
    long choiceVersion,
    @NotNull @Unmodifiable List<@NotNull ChoosableLoadoutDto> loadouts) {

  /**
   * Copies the loadouts.
   *
   * @param loadoutId the chosen loadout, or {@code null}
   * @param choiceVersion the counter
   * @param loadouts the ship's loadouts
   */
  public OwnShipChoiceDto {
    loadouts = List.copyOf(loadouts);
  }

  /**
   * Names the loadout that counts without a choice.
   *
   * @return the active loadout's name, or {@code null} without one
   */
  public @Nullable String activeName() {
    return loadouts.stream()
        .filter(ChoosableLoadoutDto::active)
        .map(ChoosableLoadoutDto::name)
        .findFirst()
        .orElse(null);
  }
}
