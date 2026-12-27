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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a reported value was computed from (REQ-LCALC-009): the parts and the weapon assignment,
 * never a note, a name the member gave or a link.
 *
 * @param parts the parts that count, in game order of their slots
 * @param assignments who fires the assigned top mounts, by slot
 */
public record ReportedSetup(
    @NotNull @Unmodifiable List<ReportedPart> parts,
    @NotNull @Unmodifiable Map<String, WeaponAssignment> assignments) {

  /**
   * Copies the setup.
   *
   * @param parts the parts
   * @param assignments the weapon assignment
   */
  public ReportedSetup {
    parts = List.copyOf(parts);
    assignments = Map.copyOf(assignments);
  }

  /**
   * Reads the setup of a resolved loadout.
   *
   * @param equipment the equipment it was resolved from
   * @param resolved the resolved loadout
   * @return the setup
   */
  static @NotNull ReportedSetup of(
      @NotNull LoadoutEquipment equipment, @NotNull ResolvedLoadout resolved) {
    List<ReportedPart> parts = new ArrayList<>();
    resolved.walk(slot -> {
      LoadoutPartDto part = slot.listed() ? LoadoutPartDto.ofNullable(slot.item()) : null;
      if (part != null) {
        parts.add(new ReportedPart(slot.path(), part.itemId(), part.name(), qualities(slot)));
      }
    });
    Map<String, WeaponAssignment> assignments =
        equipment.assignments().values().stream()
            .collect(Collectors.toMap(SlotAssignment::slot, SlotAssignment::assignment));
    return new ReportedSetup(parts, assignments);
  }

  private static @NotNull List<StoredQuality> qualities(@NotNull ResolvedSlot slot) {
    JudgedEntry judged = slot.origin() == PartOrigin.ENTRY ? slot.entry() : null;
    Provenance provenance = judged == null ? null : judged.entry().provenance();
    return provenance == null ? List.of() : StoredQuality.listOf(provenance.qualities());
  }
}
