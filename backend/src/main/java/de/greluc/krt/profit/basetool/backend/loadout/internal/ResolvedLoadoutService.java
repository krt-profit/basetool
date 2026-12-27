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

import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutView;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resolves a loadout for other modules, by the resolution the editor shows. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ResolvedLoadoutService implements ResolvedLoadoutReader {

  private final HeldLoadoutRepository held;
  private final LoadoutEquipmentStore store;
  private final ResolvedEquipmentReader reader;

  @Override
  public @NotNull Optional<ResolvedLoadoutView> read(
      @NotNull UUID memberId, @NotNull UUID loadoutId) {
    return held.findByIds(memberId, List.of(loadoutId)).stream().findFirst().map(this::resolved);
  }

  private @NotNull ResolvedLoadoutView resolved(@NotNull HeldLoadout loadout) {
    LoadoutEquipment sets =
        Objects.requireNonNull(store.allOf(List.of(loadout.header())).get(loadout.id()));
    ResolvedEquipment shown = reader.read(loadout.shipTypeId(), sets);
    return new ResolvedLoadoutView(
        loadout.id(),
        loadout.shipId(),
        loadout.counters(),
        shown.dormant(),
        shown.paint(),
        shown.slots());
  }
}
