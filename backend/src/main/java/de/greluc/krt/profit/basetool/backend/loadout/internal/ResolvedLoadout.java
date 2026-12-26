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

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A loadout resolved against the current Build (REQ-LOADOUT-024).
 *
 * @param slots the ship's top-level ports in game order
 * @param withoutSlot the entries whose slot the ship no longer has, by path
 * @param paint the paint the loadout names, or {@code null} for the factory one
 */
record ResolvedLoadout(
    @NotNull @Unmodifiable List<ResolvedSlot> slots,
    @NotNull @Unmodifiable List<SlotEntry> withoutSlot,
    @Nullable ResolvedPaint paint) {

  /** Stands for the default loadout of a ship whose ports nobody asks for. */
  static final ResolvedLoadout EMPTY = new ResolvedLoadout(List.of(), List.of(), null);

  /**
   * Copies the lists.
   *
   * @param slots the ship's top-level ports
   * @param withoutSlot the entries without a slot
   * @param paint the paint
   */
  ResolvedLoadout {
    slots = List.copyOf(slots);
    withoutSlot = List.copyOf(withoutSlot);
  }

  /**
   * Lists every entry of the member that has a slot, stale ones included.
   *
   * @return the entries by the key of their slots, in game order
   */
  @NotNull
  Map<String, PlacedEntry> placedByKey() {
    Map<String, PlacedEntry> found = new LinkedHashMap<>();
    walk(slot -> {
      JudgedEntry judged = slot.entry();
      if (judged != null) {
        found.put(SlotEntry.key(slot.path()), new PlacedEntry(slot.path(), judged));
      }
    });
    return found;
  }

  /**
   * Lists the slots a member can set, by key (REQ-LOADOUT-004, REQ-LOADOUT-029).
   *
   * @return the listed slots whose path no other port shares
   */
  @NotNull
  Map<String, ResolvedSlot> settableSlots() {
    Map<String, ResolvedSlot> settable = new HashMap<>();
    walk(slot -> {
      if (slot.settable()) {
        settable.put(SlotEntry.key(slot.path()), slot);
      }
    });
    return settable;
  }

  /**
   * Lists the top mounts a member can assign (REQ-LOADOUT-010).
   *
   * @return the slots by key
   */
  @NotNull
  Map<String, ResolvedSlot> assignableMounts() {
    Map<String, ResolvedSlot> assignable = new HashMap<>();
    for (TopMount mount : TopMount.of(this)) {
      if (mount.assignable()) {
        assignable.put(SlotEntry.key(mount.slot().path()), mount.slot());
      }
    }
    return assignable;
  }

  /**
   * Tells whether something the member set no longer holds (REQ-LOADOUT-016).
   *
   * @return {@code true} when an entry has no slot, does not fit or is retired, or the paint is
   *     stale
   */
  boolean stale() {
    return !withoutSlot.isEmpty()
        || (paint != null && paint.stale())
        || placedByKey().values().stream().map(PlacedEntry::judged).anyMatch(JudgedEntry::stale);
  }

  /**
   * Visits every port, each before the ones below it.
   *
   * @param visitor takes the ports in game order
   */
  void walk(@NotNull Consumer<ResolvedSlot> visitor) {
    walk(slots, visitor);
  }

  /**
   * Visits some siblings and the ports below them.
   *
   * @param siblings the siblings
   * @param visitor takes the ports
   */
  private static void walk(
      @NotNull List<ResolvedSlot> siblings, @NotNull Consumer<ResolvedSlot> visitor) {
    for (ResolvedSlot slot : siblings) {
      visitor.accept(slot);
      walk(slot.slots(), visitor);
    }
  }
}
