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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutAttempt;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Sets the active mark of a ship an undo holds locked. */
@Component
@RequiredArgsConstructor
class ExchangeLoadoutMarks {

  private final LoadoutStateReader states;
  private final LoadoutBatch batch;

  /**
   * Marks a loadout of a ship active, or leaves none active, whatever the mark's counter is.
   *
   * @param member the member
   * @param shipId the ship, locked by the caller
   * @param loadoutId the loadout, or {@code null} for none
   * @return how the write ended
   */
  @NotNull
  LoadoutAttempt<ActiveLoadoutDto> set(
      @NotNull UUID member, @NotNull UUID shipId, @Nullable UUID loadoutId) {
    long version = states.activeOf(member, shipId).activeVersion();
    return batch.attempt(commands ->
        commands.changeActive(member, shipId, new ActiveLoadoutRequest(loadoutId, version)));
  }
}
