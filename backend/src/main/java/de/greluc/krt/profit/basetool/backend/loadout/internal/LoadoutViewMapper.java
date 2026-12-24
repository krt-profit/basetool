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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Lists a resolved loadout's slots as members read them. */
@RequiredArgsConstructor
final class LoadoutViewMapper {

  /** The snapshot the loadout was resolved against. */
  private final LoadoutCatalogue catalogue;

  /** The recipes that craft the crafted parts, by item. */
  private final Map<UUID, List<CraftingRecipe>> recipes;

  /** Whether the reader owns the blueprint of a part, by item. */
  private final Map<UUID, Boolean> ownedBlueprints;

  /** Who fires the assigned top mounts, by slot key. */
  private final Map<String, SlotAssignment> assignments;

  /**
   * Lists the slots a member sees. A port that is no equipment is left out; a slot below it hangs
   * below the next listed slot.
   *
   * @param resolved the resolved loadout
   * @return the slots in game order, each before the ones below it
   */
  @NotNull
  List<ResolvedSlotDto> slots(@NotNull ResolvedLoadout resolved) {
    List<ResolvedSlotDto> listed = new ArrayList<>();
    collect(resolved.slots(), null, resolved.assignableMounts().keySet(), listed);
    return listed;
  }

  /**
   * Maps entries that have no slot.
   *
   * @param entries the entries
   * @return the DTOs in the same order
   */
  @NotNull
  List<SlotPartDto> unplaced(@NotNull List<SlotEntry> entries) {
    return entries.stream().map(entry -> entry.named(catalogue)).toList();
  }

  /**
   * Maps the paint.
   *
   * @param paint the paint, or {@code null}
   * @return the DTO, or {@code null} for the factory paint
   */
  static @Nullable LoadoutPaintDto paint(@Nullable ResolvedPaint paint) {
    return paint == null
        ? null
        : new LoadoutPaintDto(LoadoutPartDto.of(paint.item()), paint.stale());
  }

  /**
   * Collects the listed slots among siblings and below them.
   *
   * @param siblings the siblings
   * @param parentPath the path of the next listed slot above, or {@code null}
   * @param assignable the keys of the top mounts a member can assign
   * @param listed takes the slots
   */
  private void collect(
      @NotNull List<ResolvedSlot> siblings,
      @Nullable String parentPath,
      @NotNull Set<String> assignable,
      @NotNull List<ResolvedSlotDto> listed) {
    for (ResolvedSlot slot : siblings) {
      if (slot.kind() != null && slot.listed()) {
        LoadoutPort port = slot.port();
        boolean mount = assignable.contains(SlotEntry.key(slot.path())) && !port.pathShared();
        SlotAssignment set = mount ? assignments.get(SlotEntry.key(slot.path())) : null;
        listed.add(
            new ResolvedSlotDto(
                slot.path(),
                parentPath,
                slot.kind(),
                slot.kind().getGroup(),
                port.displayName(),
                port.displayNameDe(),
                port.minSize(),
                port.maxSize(),
                port.fixed(),
                port.pathShared(),
                slot.origin(),
                LoadoutPartDto.ofNullable(slot.item()),
                slot.unknownPart(),
                entry(slot.entry()),
                mount,
                set == null ? null : set.assignment()));
        collect(slot.slots(), slot.path(), assignable, listed);
      } else {
        collect(slot.slots(), parentPath, assignable, listed);
      }
    }
  }

  /**
   * Maps the member's entry on a slot.
   *
   * @param judged the entry, or {@code null}
   * @return the DTO, or {@code null} without an entry
   */
  private @Nullable ResolvedEntryDto entry(@Nullable JudgedEntry judged) {
    if (judged == null) {
      return null;
    }
    UUID itemId = judged.entry().itemId();
    return itemId == null
        ? ResolvedEntryDto.of(judged, null, List.of(), null)
        : ResolvedEntryDto.of(
            judged,
            item(itemId),
            recipes.getOrDefault(itemId, List.of()),
            ownedBlueprints.get(itemId));
  }

  /**
   * Reads an item from the snapshot.
   *
   * @param itemId the item, or {@code null}
   * @return its facts, or {@code null} without an item
   */
  private @Nullable LoadoutItem item(@Nullable UUID itemId) {
    return itemId == null ? null : catalogue.item(itemId);
  }
}
