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
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A slot members see, with its place among the others (REQ-LOADOUT-029).
 *
 * @param slot the slot
 * @param kind the equipment it takes
 * @param parentPath the path of the next listed slot above it, or {@code null}
 */
record ListedSlot(
    @NotNull ResolvedSlot slot, @NotNull LoadoutSlotKind kind, @Nullable String parentPath) {

  /**
   * Lists the slots a member sees. A port that is no equipment is left out; a slot below it hangs
   * below the next listed slot.
   *
   * @param resolved the resolved loadout
   * @return the slots in game order, each before the ones below it
   */
  static @NotNull List<ListedSlot> of(@NotNull ResolvedLoadout resolved) {
    List<ListedSlot> listed = new ArrayList<>();
    collect(resolved.slots(), null, listed);
    return listed;
  }

  /**
   * Collects the listed slots among siblings and below them.
   *
   * @param siblings the siblings
   * @param parentPath the path of the next listed slot above, or {@code null}
   * @param listed takes the slots
   */
  private static void collect(
      @NotNull List<ResolvedSlot> siblings,
      @Nullable String parentPath,
      @NotNull List<ListedSlot> listed) {
    for (ResolvedSlot slot : siblings) {
      if (slot.kind() != null && slot.listed()) {
        listed.add(new ListedSlot(slot, slot.kind(), parentPath));
        collect(slot.slots(), slot.path(), listed);
      } else {
        collect(slot.slots(), parentPath, listed);
      }
    }
  }
}
