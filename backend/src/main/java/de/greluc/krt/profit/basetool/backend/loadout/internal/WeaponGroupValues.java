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

import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Splits what the weapons of a loadout deal by who fires them (REQ-LCALC-006). */
final class WeaponGroupValues {

  private WeaponGroupValues() {}

  /**
   * Adds up the weapons of each group. A weapon that belongs to no group of its own is the pilot's,
   * so the groups together hold every weapon once.
   *
   * @param weapons the weapons in game order
   * @param mounts who fires each top mount, in game order
   * @return the pilot's group, then the others in game order; a group without a weapon is left out
   */
  @NotNull
  @Unmodifiable
  static List<LoadoutWeaponGroupDto> of(
      @NotNull List<MountedWeapon> weapons, @NotNull List<WeaponGroups.FiredMount> mounts) {
    List<LoadoutWeaponDto> pilots = new ArrayList<>();
    IdentityHashMap<ResolvedSlot, List<LoadoutWeaponDto>> ofSlots = new IdentityHashMap<>();
    List<OwnGroup> own = new ArrayList<>();
    for (WeaponGroups.FiredMount fired : mounts) {
      if (fired.firedBy() == WeaponAssignment.OWN_GROUP) {
        OwnGroup group = new OwnGroup(fired.mount(), new ArrayList<>());
        own.add(group);
        assign(fired.mount().slot(), group.weapons(), ofSlots);
      }
    }
    for (MountedWeapon weapon : weapons) {
      ofSlots.getOrDefault(weapon.slot(), pilots).add(weapon.values());
    }
    List<LoadoutWeaponGroupDto> groups = new ArrayList<>();
    if (!pilots.isEmpty()) {
      groups.add(group(null, pilots));
    }
    own.stream()
        .filter(group -> !group.weapons().isEmpty())
        .forEach(group -> groups.add(group(group.mount(), group.weapons())));
    return List.copyOf(groups);
  }

  /**
   * Lets a slot and everything below it belong to one group.
   *
   * @param slot the slot
   * @param weapons takes the weapons of the group
   * @param ofSlots receives the group by the slot itself, since several slots can share a path
   */
  private static void assign(
      @NotNull ResolvedSlot slot,
      @NotNull List<LoadoutWeaponDto> weapons,
      @NotNull IdentityHashMap<ResolvedSlot, List<LoadoutWeaponDto>> ofSlots) {
    ofSlots.put(slot, weapons);
    slot.slots().forEach(below -> assign(below, weapons, ofSlots));
  }

  private static @NotNull LoadoutWeaponGroupDto group(
      @Nullable TopMount mount, @NotNull List<LoadoutWeaponDto> weapons) {
    return new LoadoutWeaponGroupDto(
        mount == null ? null : mount.slot().named(),
        mount != null && mount.pointDefence(),
        DamageValues.alpha(weapons),
        DamageValues.nominalDps(weapons),
        DamageValues.beamDps(weapons),
        weapons.stream().map(weapon -> weapon.part().slot()).toList());
  }

  /**
   * A weapon with the slot that holds it.
   *
   * @param slot the slot
   * @param values what it deals
   */
  record MountedWeapon(@NotNull ResolvedSlot slot, @NotNull LoadoutWeaponDto values) {}

  /**
   * A mount that is a group of its own.
   *
   * @param mount the mount
   * @param weapons takes its weapons
   */
  private record OwnGroup(@NotNull TopMount mount, @NotNull List<LoadoutWeaponDto> weapons) {}
}
