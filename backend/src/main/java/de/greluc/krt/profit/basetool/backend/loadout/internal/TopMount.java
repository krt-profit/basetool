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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * A topmost slot of a ship that holds a weapon or a weapon mount (REQ-LOADOUT-010). A factory part
 * whose type is not known is judged by the types of its port.
 *
 * @param slot the slot
 * @param pointDefence whether it holds a point-defence turret, always a group of its own
 */
record TopMount(@NotNull ResolvedSlot slot, boolean pointDefence) {

  /** The equipment that is a weapon or carries weapons. */
  private static final Set<LoadoutSlotKind> WEAPONS_AND_MOUNTS =
      Collections.unmodifiableSet(
          EnumSet.of(
              LoadoutSlotKind.WEAPON_GUN, LoadoutSlotKind.TURRET, LoadoutSlotKind.TURRET_BASE));

  /** The type and subtype of a point-defence turret in the game files. */
  private static final String POINT_DEFENCE = "Turret.PDCTurret";

  /**
   * Lists the top mounts of a loadout.
   *
   * @param resolved the resolved loadout
   * @return the top mounts in game order
   */
  static @NotNull List<TopMount> of(@NotNull ResolvedLoadout resolved) {
    List<TopMount> mounts = new ArrayList<>();
    collect(resolved.slots(), mounts);
    return mounts;
  }

  /**
   * Tells whether a member can say who fires it.
   *
   * @return {@code false} for point defence and for a path that names no single slot
   */
  boolean assignable() {
    return !pointDefence && slot.settable();
  }

  private static void collect(
      @NotNull List<ResolvedSlot> siblings, @NotNull List<TopMount> mounts) {
    for (ResolvedSlot slot : siblings) {
      if (slot.listed() && holdsWeaponOrMount(slot)) {
        mounts.add(new TopMount(slot, holdsPointDefence(slot)));
      } else {
        collect(slot.slots(), mounts);
      }
    }
  }

  private static boolean holdsWeaponOrMount(@NotNull ResolvedSlot slot) {
    String type = slot.partType();
    return type == null
        ? slot.unknownPart() && takesNothingElse(slot)
        : WEAPONS_AND_MOUNTS.contains(LoadoutSlotKind.ofType(type));
  }

  /**
   * Tells whether a slot takes weapons and weapon mounts only, so a part of unknown type is one.
   *
   * @param slot the slot
   * @return {@code false} when it takes other equipment as well, such as a module
   */
  private static boolean takesNothingElse(@NotNull ResolvedSlot slot) {
    return WEAPONS_AND_MOUNTS.contains(slot.kind())
        && slot.port().types().stream()
            .map(LoadoutSlotKind::ofType)
            .filter(Objects::nonNull)
            .allMatch(WEAPONS_AND_MOUNTS::contains);
  }

  private static boolean holdsPointDefence(@NotNull ResolvedSlot slot) {
    if (slot.partType() == null) {
      return slot.port().types().contains(POINT_DEFENCE);
    }
    LoadoutItem item = slot.item();
    LoadoutFactoryPart factoryPart = slot.factoryPart();
    String subType =
        item != null ? item.subType() : factoryPart == null ? null : factoryPart.subType();
    return POINT_DEFENCE.equals(slot.partType() + "." + subType);
  }
}
