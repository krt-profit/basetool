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

import de.greluc.krt.profit.basetool.frontend.loadout.model.Acquisition;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEdit;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/** Changes what a draft states about the origin of its parts (REQ-LOADOUT-007). */
final class ProvenanceEdits {

  /** The quality of a position nothing is stated for. */
  private static final int DEFAULT_QUALITY = 500;

  private ProvenanceEdits() {}

  /**
   * States how the member got parts. A slot without an entry gets one with the part it holds, and
   * only a crafted part keeps its blueprint and qualities.
   *
   * @param current the draft's state
   * @param edit the edit
   * @return the entries after the edit
   */
  static @NotNull List<SlotEntryRequest> acquired(
      @NotNull LoadoutPreviewRequest current, @NotNull LoadoutEdit.Acquire edit) {
    Map<String, SlotEntryRequest> entries = new LinkedHashMap<>();
    current.entries().forEach(entry -> entries.put(EquipmentChanges.key(entry.slot()), entry));
    for (String slot : edit.slots()) {
      entries.putIfAbsent(
          EquipmentChanges.key(slot),
          new SlotEntryRequest(slot, edit.itemId(), null, null, List.of()));
    }
    boolean crafted = edit.acquisition() == Acquisition.CRAFTED;
    return changed(
        List.copyOf(entries.values()),
        edit.slots(),
        entry ->
            new SlotEntryRequest(
                entry.slot(),
                entry.itemId(),
                edit.acquisition(),
                crafted ? entry.blueprintGuid() : null,
                crafted ? entry.qualities() : List.of()));
  }

  /**
   * Names the blueprint of crafted parts and drops the qualities of the former one.
   *
   * @param current the draft's state
   * @param edit the edit
   * @return the entries after the edit
   */
  static @NotNull List<SlotEntryRequest> madeFrom(
      @NotNull LoadoutPreviewRequest current, @NotNull LoadoutEdit.ChooseBlueprint edit) {
    return changed(
        current.entries(),
        edit.slots(),
        entry ->
            entry.acquisition() == Acquisition.CRAFTED
                ? new SlotEntryRequest(
                    entry.slot(),
                    entry.itemId(),
                    Acquisition.CRAFTED,
                    edit.blueprintGuid(),
                    List.of())
                : entry);
  }

  /**
   * States one quality of crafted parts; the default quality is the same as none. The parts then
   * come from the blueprint the quality belongs to, and the qualities of another one are dropped.
   *
   * @param current the draft's state
   * @param edit the edit
   * @return the entries after the edit
   */
  static @NotNull List<SlotEntryRequest> stated(
      @NotNull LoadoutPreviewRequest current, @NotNull LoadoutEdit.StateQuality edit) {
    return changed(
        current.entries(),
        edit.slots(),
        entry -> entry.acquisition() == Acquisition.CRAFTED ? stated(entry, edit) : entry);
  }

  private static @NotNull SlotEntryRequest stated(
      @NotNull SlotEntryRequest entry, @NotNull LoadoutEdit.StateQuality edit) {
    boolean sameRecipe =
        entry.blueprintGuid() == null || entry.blueprintGuid().equals(edit.blueprintGuid());
    List<PartQualityDto> qualities =
        new ArrayList<>(
            sameRecipe && entry.qualities() != null ? entry.qualities() : List.of());
    qualities.removeIf(quality -> quality.position().equals(edit.position()));
    if (edit.quality() != null && edit.quality() != DEFAULT_QUALITY) {
      qualities.add(new PartQualityDto(edit.position(), edit.quality()));
    }
    return new SlotEntryRequest(
        entry.slot(), entry.itemId(), entry.acquisition(), edit.blueprintGuid(), qualities);
  }

  /**
   * Changes the entries of some slots that hold a part.
   *
   * @param entries the entries
   * @param slots the slots
   * @param change what to do with an entry
   * @return the entries after the change
   */
  private static @NotNull List<SlotEntryRequest> changed(
      @NotNull List<SlotEntryRequest> entries,
      @NotNull List<String> slots,
      @NotNull UnaryOperator<SlotEntryRequest> change) {
    Set<String> keys = slots.stream().map(EquipmentChanges::key).collect(Collectors.toSet());
    return entries.stream()
        .map(entry ->
            entry.itemId() != null && keys.contains(EquipmentChanges.key(entry.slot()))
                ? change.apply(entry)
                : entry)
        .toList();
  }
}
