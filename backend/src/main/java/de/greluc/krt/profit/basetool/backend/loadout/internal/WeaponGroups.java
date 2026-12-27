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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Tells who fires each top mount of a loadout: the member's assignment, or the preset of p4kx's
 * formula version 2 without one (REQ-LCALC-006). A top mount belongs to one weapon group with
 * everything below it.
 */
final class WeaponGroups {

  private WeaponGroups() {}

  /**
   * Resolves the weapon groups of a loadout.
   *
   * @param resolved the resolved loadout
   * @param crewSize the crew the ship type seats, or {@code null} when the catalogue does not say
   * @param assignments who fires the assigned top mounts, by {@link SlotEntry#key}
   * @param parts the parts the loadout mounts, with what the catalogue states about each
   * @return every top mount with who fires it, in game order
   */
  @NotNull
  @Unmodifiable
  static List<FiredMount> of(
      @NotNull ResolvedLoadout resolved,
      @Nullable Integer crewSize,
      @NotNull Map<String, SlotAssignment> assignments,
      @NotNull List<CountedPart> parts) {
    IdentityHashMap<ResolvedSlot, Boolean> pilotCanFire = pilotCanFire(parts);
    return TopMount.of(resolved).stream()
        .map(mount ->
            new FiredMount(
                mount, firedBy(mount, crewSize == null ? 0 : crewSize, assignments, pilotCanFire)))
        .toList();
  }

  /**
   * Collects what the game files say about the pilot firing the mounted parts.
   *
   * @param parts the mounted parts
   * @return the answer by the slot itself, since several slots can share a path; a part the game
   *     files say nothing about is absent
   */
  private static @NotNull IdentityHashMap<ResolvedSlot, Boolean> pilotCanFire(
      @NotNull List<CountedPart> parts) {
    IdentityHashMap<ResolvedSlot, Boolean> stated = new IdentityHashMap<>();
    for (CountedPart part : parts) {
      PilotControlValues control = part.values().pilotControl();
      if (control != null) {
        stated.put(part.slot(), control.vehiclePilot());
      }
    }
    return stated;
  }

  private static @NotNull WeaponAssignment firedBy(
      @NotNull TopMount mount,
      int crewSize,
      @NotNull Map<String, SlotAssignment> assignments,
      @NotNull IdentityHashMap<ResolvedSlot, Boolean> pilotCanFire) {
    SlotAssignment assigned =
        mount.assignable() ? assignments.get(SlotEntry.key(mount.slot().path())) : null;
    return assigned == null ? preset(mount, crewSize, pilotCanFire) : assigned.assignment();
  }

  /**
   * Applies the preset: point defence fires alone, a crew of one fires everything, then the game
   * files decide, then a turret base or a mount that holds mounts is a gunner's.
   *
   * @param mount the top mount
   * @param crewSize the crew, or {@code 0} while unknown
   * @param pilotCanFire what the game files say, by slot
   * @return who fires the mount
   */
  private static @NotNull WeaponAssignment preset(
      @NotNull TopMount mount,
      int crewSize,
      @NotNull IdentityHashMap<ResolvedSlot, Boolean> pilotCanFire) {
    if (mount.pointDefence()) {
      return WeaponAssignment.OWN_GROUP;
    }
    if (crewSize == 1) {
      return WeaponAssignment.PILOT;
    }
    ResolvedSlot slot = mount.slot();
    Boolean stated = pilotCanFire.get(slot);
    boolean pilot =
        stated == null
            ? kind(slot) != LoadoutSlotKind.TURRET_BASE && !holdsMount(slot.slots())
            : stated;
    return pilot ? WeaponAssignment.PILOT : WeaponAssignment.OWN_GROUP;
  }

  private static boolean holdsMount(@NotNull List<ResolvedSlot> slots) {
    return slots.stream()
        .anyMatch(slot -> {
          LoadoutSlotKind kind = kind(slot);
          return kind == LoadoutSlotKind.TURRET
              || kind == LoadoutSlotKind.TURRET_BASE
              || holdsMount(slot.slots());
        });
  }

  /**
   * Tells what is mounted on a slot.
   *
   * @param slot the slot
   * @return the kind of its part, the port's when the part's type is not known, or {@code null}
   *     without a part that is equipment
   */
  private static @Nullable LoadoutSlotKind kind(@NotNull ResolvedSlot slot) {
    String type = slot.partType();
    if (type != null) {
      return LoadoutSlotKind.ofType(type);
    }
    return slot.unknownPart() ? slot.kind() : null;
  }

  /**
   * A top mount with who fires it.
   *
   * @param mount the top mount
   * @param firedBy the pilot, or a group of its own
   */
  record FiredMount(@NotNull TopMount mount, @NotNull WeaponAssignment firedBy) {}
}
