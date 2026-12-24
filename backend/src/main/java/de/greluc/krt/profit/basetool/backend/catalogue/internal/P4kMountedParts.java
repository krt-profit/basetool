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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipPlayability;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/**
 * Collects the parts a member's loadout can hold that are neither an item nor a vehicle
 * (REQ-P4K-123), one loadout at a time: those a player ship mounts, and those an item a ship slot
 * takes brings along.
 */
final class P4kMountedParts {

  private final P4kRowIds items;

  /** The ships and items whose loadouts count. */
  private final Set<UUID> owners = new HashSet<>();

  private final Set<UUID> vehicles = new HashSet<>();
  private final Set<UUID> guids = new HashSet<>();

  /**
   * Starts the collection.
   *
   * @param ships the catalogue's ships
   * @param listed the catalogue's items
   * @param items the items by P4K GUID
   */
  P4kMountedParts(
      @NotNull List<P4kShipDto> ships, @NotNull List<P4kItemDto> listed, @NotNull P4kRowIds items) {
    this.items = items;
    for (P4kShipDto ship : ships) {
      UUID guid = ship.parsedGuid();
      if (guid == null) {
        continue;
      }
      vehicles.add(guid);
      if (P4kClosedSet.parse(P4kShipPlayability.class, ship.playability())
          == P4kShipPlayability.PLAYER) {
        owners.add(guid);
      }
    }
    for (P4kItemDto item : listed) {
      UUID guid = item.parsedGuid();
      if (guid != null && fitsShipSlot(item) && items.id(item.guid()) != null) {
        owners.add(guid);
      }
    }
  }

  private static boolean fitsShipSlot(@NotNull P4kItemDto item) {
    String type = item.type().value();
    return type != null && LoadoutSlotKind.ofType(type) != null;
  }

  /**
   * Takes the loadout of a ship or an item; one that is neither a player ship's nor that of an item
   * a member can put on a slot is ignored.
   *
   * @param loadout the loadout
   */
  void accept(@NotNull P4kLoadoutDto loadout) {
    UUID owner = P4kGuids.parse(loadout.entityGuid());
    if (owner != null && owners.contains(owner)) {
      collect(loadout.ports());
    }
  }

  private void collect(@Nullable List<P4kLoadoutPortDto> ports) {
    if (ports == null) {
      return;
    }
    for (P4kLoadoutPortDto port : ports) {
      UUID guid = P4kGuids.parse(port.itemGuid());
      if (guid != null && !vehicles.contains(guid) && items.id(port.itemGuid()) == null) {
        guids.add(guid);
      }
      collect(port.ports());
    }
  }

  /**
   * Returns the parts found so far.
   *
   * @return a view of their GUIDs
   */
  @NotNull
  @UnmodifiableView
  Set<UUID> guids() {
    return Collections.unmodifiableSet(guids);
  }
}
