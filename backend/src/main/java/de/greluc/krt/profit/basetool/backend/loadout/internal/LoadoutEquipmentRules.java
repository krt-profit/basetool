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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Checks what a save newly sets or changes (REQ-LOADOUT-005, REQ-LOADOUT-011). An entry and a paint
 * that stay as they were are never judged, so a stale one blocks no other change.
 */
@Component
@RequiredArgsConstructor
class LoadoutEquipmentRules {

  private final LoadoutCatalogueReader catalogueReader;

  /**
   * Checks the changed entries and the changed paint of a save.
   *
   * @param shipTypeId the ship's type
   * @param wanted the equipment after the save
   * @param change what the save changes
   * @return the change with every written slot spelled as the catalogue spells it
   * @throws NotFoundException when the save names an item the catalogue does not hold
   * @throws RetiredGameItemException when a changed entry or paint names a retired item
   * @throws LoadoutRefusedException when a changed entry names no slot a member can set, its part
   *     does not fit, or the paint belongs to another ship type
   */
  @NotNull
  LoadoutEquipmentChange checked(
      @NotNull UUID shipTypeId,
      @NotNull LoadoutEquipment wanted,
      @NotNull LoadoutEquipmentChange change) {
    LoadoutCatalogue catalogue = catalogueReader.read(Set.of(shipTypeId), wanted.itemIds());
    for (UUID itemId : wanted.itemIds()) {
      item(catalogue, itemId);
    }
    if (change.paintChanged() && change.paintItemId() != null) {
      requirePaint(catalogue, shipTypeId, change.paintItemId());
    }
    List<PlacedEntry> placed =
        placed(
            change.written(),
            LoadoutResolver.resolve(shipTypeId, wanted, catalogue).placedEntries());
    requireFits(placed);
    return change.writing(placed.stream().map(PlacedEntry::spelled).toList());
  }

  /**
   * Finds the slots of the changed entries and refuses a path that is no slot a member can set.
   *
   * @param written the changed entries
   * @param all every entry that has a slot
   * @return the changed entries with their slots
   * @throws LoadoutRefusedException when a changed entry found no slot
   */
  private static @NotNull List<PlacedEntry> placed(
      @NotNull List<SlotEntry> written, @NotNull List<PlacedEntry> all) {
    Map<String, PlacedEntry> byKey = new HashMap<>();
    all.forEach(entry -> byKey.put(SlotEntry.key(entry.path()), entry));
    List<PlacedEntry> found = new ArrayList<>(written.size());
    List<String> missing = new ArrayList<>();
    for (SlotEntry entry : written) {
      PlacedEntry place = byKey.get(entry.key());
      if (place == null) {
        missing.add(entry.slot());
      } else {
        found.add(place);
      }
    }
    if (!missing.isEmpty()) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE, missing);
    }
    return found;
  }

  /**
   * Refuses changed entries whose part is retired or does not fit.
   *
   * @param changed the changed entries with their slots
   * @throws RetiredGameItemException when a changed entry names a retired item
   * @throws LoadoutRefusedException when the part of a changed entry does not fit
   */
  private static void requireFits(@NotNull List<PlacedEntry> changed) {
    List<String> misfits = new ArrayList<>();
    for (PlacedEntry place : changed) {
      JudgedEntry judged = place.judged();
      SlotEntry entry = judged.entry();
      if (judged.retired() && entry.itemId() != null) {
        throw new RetiredGameItemException(entry.itemId());
      }
      if (judged.stale()) {
        misfits.add(entry.slot());
      }
    }
    if (!misfits.isEmpty()) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT, misfits);
    }
  }

  /**
   * Refuses a paint that is no selectable paint of the ship type.
   *
   * @param catalogue the snapshot
   * @param shipTypeId the ship's type
   * @param paintItemId the paint
   * @throws RetiredGameItemException when the paint is retired
   * @throws LoadoutRefusedException when it belongs to no or another ship type
   */
  private static void requirePaint(
      @NotNull LoadoutCatalogue catalogue, @NotNull UUID shipTypeId, @NotNull UUID paintItemId) {
    if (!catalogue.paints(shipTypeId).contains(paintItemId)) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_PAINT_NOT_OF_SHIP_TYPE);
    }
    if (!item(catalogue, paintItemId).selectable()) {
      throw new RetiredGameItemException(paintItemId);
    }
  }

  /**
   * Returns an item a save names.
   *
   * @param catalogue the snapshot
   * @param itemId the item
   * @return its facts
   * @throws NotFoundException when the catalogue does not hold it
   */
  private static @NotNull LoadoutItem item(
      @NotNull LoadoutCatalogue catalogue, @NotNull UUID itemId) {
    LoadoutItem item = catalogue.item(itemId);
    if (item == null) {
      throw new NotFoundException("Game item not found");
    }
    return item;
  }
}
