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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One port of a ship as a loadout equips it, with the part that counts (REQ-LOADOUT-024). It holds
 * hidden ports and ports without equipment as well, which no surface lists.
 *
 * @param path the port names from the ship down, joined with {@code /}
 * @param port the port, of the ship's tree or of the part mounted above
 * @param kind the equipment it takes, or {@code null} when it is no slot
 * @param listed whether it is a slot a member sees (REQ-LOADOUT-029)
 * @param origin where the part comes from
 * @param itemId the part that counts, or {@code null} when the slot is empty or holds a factory
 *     part the catalogue does not know
 * @param item the facts of that part, or {@code null}
 * @param factoryPart what the catalogue states about a factory part that is no item, or {@code
 *     null}
 * @param entry the member's entry, a stale one included, or {@code null} without one
 * @param slots the ports below, those of the part that counts
 * @param slotsStated whether the catalogue states the ports below
 */
record ResolvedSlot(
    @NotNull String path,
    @NotNull LoadoutPort port,
    @Nullable LoadoutSlotKind kind,
    boolean listed,
    @NotNull PartOrigin origin,
    @Nullable UUID itemId,
    @Nullable LoadoutItem item,
    @Nullable LoadoutFactoryPart factoryPart,
    @Nullable JudgedEntry entry,
    @NotNull @Unmodifiable List<ResolvedSlot> slots,
    boolean slotsStated) {

  /**
   * Copies the ports below.
   *
   * @param path the port's path
   * @param port the port
   * @param kind the equipment it takes
   * @param listed whether a member sees it
   * @param origin where the part comes from
   * @param itemId the part that counts
   * @param item the facts of that part
   * @param factoryPart what is stated about a factory part that is no item
   * @param entry the member's entry
   * @param slots the ports below
   * @param slotsStated whether the catalogue states them
   */
  ResolvedSlot {
    slots = List.copyOf(slots);
  }

  /**
   * Returns the slot as it is with another part and nothing below it.
   *
   * @param part the part
   * @return the slot, without an entry
   */
  @NotNull
  ResolvedSlot mounting(@NotNull LoadoutItem part) {
    return new ResolvedSlot(
        path, port, kind, listed, PartOrigin.ENTRY, part.id(), part, null, null, List.of(), true);
  }

  /**
   * Names the slot with its part.
   *
   * @return the slot's path and the part, without a part when the catalogue does not know it
   */
  @NotNull
  SlotPartDto named() {
    return new SlotPartDto(path, LoadoutPartDto.ofNullable(item));
  }

  /**
   * Tells whether a member can set something on the port.
   *
   * @return {@code true} for a listed slot whose path no other port shares
   */
  boolean settable() {
    return listed && !port.pathShared();
  }

  /**
   * Tells whether the member's entry puts another part on the port than its factory one, an empty
   * slot in place of a factory part included.
   *
   * @return {@code false} for a port without an entry that counts, and for an entry that names the
   *     factory part
   */
  boolean deviates() {
    if (origin != PartOrigin.ENTRY) {
      return false;
    }
    return itemId == null
        ? port.itemGuid() != null || port.itemUnresolved()
        : !itemId.equals(port.itemId());
  }

  /**
   * Returns what the ship uses the mounted cargo grid for; the use belongs to the factory grid of
   * the port.
   *
   * @return the use, or {@code null} when it is not stated or the member mounted another part
   */
  @Nullable
  CargoPurpose cargoPurpose() {
    return deviates() ? null : port.cargoPurpose();
  }

  /**
   * Returns the item type of the part.
   *
   * @return the type as the game files spell it, or {@code null} without a part or a known type
   */
  @Nullable
  String partType() {
    if (item != null) {
      return item.type();
    }
    return factoryPart == null ? null : factoryPart.type();
  }

  /**
   * Tells whether the port holds a part of an item type.
   *
   * @param type the item type as the game files spell it
   * @return whether its part has the type; when no item type is known, whether the port takes it
   */
  boolean holds(@NotNull String type) {
    String partType = partType();
    return partType == null ? takes(type) : type.equals(partType);
  }

  /**
   * Tells whether the port takes parts of an item type.
   *
   * @param type the item type as the game files spell it
   * @return {@code true} when one of its entries names the type
   */
  boolean takes(@NotNull String type) {
    return port.types().stream().map(LoadoutSlotKind::withoutSubType).anyMatch(type::equals);
  }

  /**
   * Tells whether the port holds a factory part that is no catalogue item.
   *
   * @return {@code true} when a part is mounted that has no catalogue item
   */
  boolean unknownPart() {
    return origin != PartOrigin.ENTRY
        && item == null
        && (port.itemGuid() != null || port.itemUnresolved());
  }
}
