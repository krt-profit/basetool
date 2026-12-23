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
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.ArrayList;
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
   *     does not fit, a changed assignment names no top mount that takes one, or the paint belongs
   *     to another ship type
   */
  @NotNull
  LoadoutEquipmentChange checked(
      @NotNull UUID shipTypeId,
      @NotNull LoadoutEquipment wanted,
      @NotNull LoadoutEquipmentChange change) {
    ResolvedLoadout resolved =
        LoadoutResolver.resolve(shipTypeId, wanted, catalogueOf(shipTypeId, wanted));
    if (change.paintChanged() && resolved.paint() != null) {
      requirePaint(resolved.paint());
    }
    return change.writing(
        fitting(change.entries().written(), resolved),
        assignable(change.assignments().written(), resolved));
  }

  /**
   * Reads the catalogue as far as some equipment names it.
   *
   * @param shipTypeId the ship's type
   * @param equipment the equipment
   * @return a snapshot that holds the ship type and every named item
   * @throws NotFoundException when the equipment names an item the catalogue does not hold
   */
  @NotNull
  LoadoutCatalogue catalogueOf(@NotNull UUID shipTypeId, @NotNull LoadoutEquipment equipment) {
    Set<UUID> itemIds = equipment.itemIds();
    LoadoutCatalogue catalogue = catalogueReader.read(Set.of(shipTypeId), itemIds);
    if (itemIds.stream().anyMatch(itemId -> catalogue.item(itemId) == null)) {
      throw new NotFoundException("Game item not found");
    }
    return catalogue;
  }

  /**
   * Refuses entries that are on no slot a member can set, or do not fit there.
   *
   * @param entries the entries, which the resolved loadout holds
   * @param resolved the loadout with them
   * @return the entries with their slots spelled as the catalogue spells them
   * @throws RetiredGameItemException when an entry names a retired item
   * @throws LoadoutRefusedException when an entry has no such slot or does not fit
   */
  static @NotNull List<SlotEntry> fitting(
      @NotNull List<SlotEntry> entries, @NotNull ResolvedLoadout resolved) {
    List<PlacedEntry> placed = placed(entries, resolved.placedByKey());
    requireFits(placed);
    return placed.stream().map(PlacedEntry::spelled).toList();
  }

  /**
   * Refuses changed weapon assignments on a slot that takes none.
   *
   * @param written the changed assignments
   * @param resolved the loadout after the save
   * @return the assignments with their slots spelled as the catalogue spells them
   * @throws LoadoutRefusedException when a slot is no top mount or holds point defence
   */
  private static @NotNull List<SlotAssignment> assignable(
      @NotNull List<SlotAssignment> written, @NotNull ResolvedLoadout resolved) {
    Map<String, ResolvedSlot> mounts = resolved.assignableMounts();
    List<SlotAssignment> spelled = new ArrayList<>(written.size());
    List<String> refused = new ArrayList<>();
    for (SlotAssignment assignment : written) {
      ResolvedSlot mount = mounts.get(assignment.key());
      if (mount == null) {
        refused.add(assignment.slot());
      } else {
        spelled.add(assignment.spelled(mount.path()));
      }
    }
    if (!refused.isEmpty()) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_SLOT_NOT_ASSIGNABLE, refused);
    }
    return List.copyOf(spelled);
  }

  /**
   * Finds the slots of the changed entries and refuses a path that is no slot a member can set.
   *
   * @param written the changed entries
   * @param byKey every entry that has a slot, by its key
   * @return the changed entries with their slots
   * @throws LoadoutRefusedException when a changed entry found no slot
   */
  private static @NotNull List<PlacedEntry> placed(
      @NotNull List<SlotEntry> written, @NotNull Map<String, PlacedEntry> byKey) {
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
   * @param paint the paint
   * @throws RetiredGameItemException when the paint is retired
   * @throws LoadoutRefusedException when it belongs to no or another ship type
   */
  private static void requirePaint(@NotNull ResolvedPaint paint) {
    if (!paint.ofShipType()) {
      throw new LoadoutRefusedException(LoadoutProblemCode.LOADOUT_PAINT_NOT_OF_SHIP_TYPE);
    }
    if (paint.stale()) {
      throw new RetiredGameItemException(paint.item().id());
    }
  }
}
