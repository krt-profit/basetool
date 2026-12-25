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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.ChangedElsewhere;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ResolvedSlotDto;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Names what differs between the state a draft started from and the newer one (REQ-LOADOUT-032).
 */
@Component
@RequiredArgsConstructor
class ChangesElsewhere {

  /** The most slots the notice names. */
  private static final int MAX_NAMED = 5;

  private static final String LEVEL_SEPARATOR = " › ";

  private final SlotNames names;

  /**
   * Names the differences.
   *
   * @param before what the loadout set when the draft started
   * @param now what it sets at present
   * @param resolved the present state resolved, or {@code null} when it could not be read
   * @param locale the page's language
   * @return the differences
   */
  @NotNull
  ChangedElsewhere between(
      @NotNull LoadoutPreviewRequest before,
      @NotNull LoadoutPreviewRequest now,
      @Nullable LoadoutPreviewDto resolved,
      @NotNull Locale locale) {
    EquipmentChanges changes = EquipmentChanges.between(before, now);
    Map<String, ChangedElsewhere.Slot> bySlot =
        named(resolved == null ? List.of() : resolved.slots(), locale);
    List<ChangedElsewhere.Slot> slots =
        changes.slots().stream()
            .limit(MAX_NAMED)
            .map(change ->
                bySlot.getOrDefault(
                    EquipmentChanges.key(change.slot()),
                    new ChangedElsewhere.Slot(change.slot(), null)))
            .toList();
    return new ChangedElsewhere(
        slots,
        changes.slots().size() - slots.size(),
        !changes.assignments().isEmpty(),
        changes.paint() != null);
  }

  private @NotNull Map<String, ChangedElsewhere.Slot> named(
      @NotNull List<ResolvedSlotDto> slots, @NotNull Locale locale) {
    List<SlotNames.SlotName> slotNames = names.of(slots, locale);
    Map<String, ChangedElsewhere.Slot> bySlot = new HashMap<>();
    for (int index = 0; index < slots.size(); index++) {
      ResolvedSlotDto slot = slots.get(index);
      ChangedElsewhere.Slot above =
          slot.parentPath() == null ? null : bySlot.get(EquipmentChanges.key(slot.parentPath()));
      String name = slotNames.get(index).text();
      bySlot.putIfAbsent(
          EquipmentChanges.key(slot.path()),
          new ChangedElsewhere.Slot(
              above == null ? name : above.name() + LEVEL_SEPARATOR + name,
              slot.part() == null ? null : slot.part().displayName(locale)));
    }
    return bySlot;
  }
}
