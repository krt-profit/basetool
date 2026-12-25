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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.PartQualityDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotEntryRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How one state of a loadout differs from another one (REQ-LOADOUT-032).
 *
 * @param slots the slots whose entry differs
 * @param paint the paint, or {@code null} when it is the same
 * @param assignments the top mounts whose assignment differs
 */
record EquipmentChanges(
    @NotNull @Unmodifiable List<Change<SlotEntryRequest>> slots,
    @Nullable PaintChange paint,
    @NotNull @Unmodifiable List<Change<SlotAssignmentDto>> assignments) {

  /**
   * One slot that differs.
   *
   * @param slot the slot's path
   * @param value what the later state sets there, or {@code null} for nothing
   * @param <V> what a state sets on a slot
   */
  record Change<V>(@NotNull String slot, @Nullable V value) {}

  /**
   * The paint of the later state.
   *
   * @param itemId the paint, or {@code null} for the factory paint
   */
  record PaintChange(@Nullable UUID itemId) {}

  /**
   * Compares two states; slot paths are compared ignoring case.
   *
   * @param before the earlier state
   * @param after the later state
   * @return what the later state sets otherwise
   */
  static @NotNull EquipmentChanges between(
      @NotNull LoadoutPreviewRequest before, @NotNull LoadoutPreviewRequest after) {
    return new EquipmentChanges(
        changes(before.entries(), after.entries(), SlotEntryRequest::slot, EquipmentChanges::same),
        Objects.equals(before.paintItemId(), after.paintItemId())
            ? null
            : new PaintChange(after.paintItemId()),
        changes(
            before.assignments(),
            after.assignments(),
            SlotAssignmentDto::slot,
            (one, two) -> one.assignment() == two.assignment()));
  }

  /**
   * Counts the changes.
   *
   * @return the number of slots, top mounts and paints that differ
   */
  int count() {
    return slots.size() + assignments.size() + (paint == null ? 0 : 1);
  }

  /**
   * Puts the changes on another state. Where that state changed the same slot, this change wins.
   *
   * @param state the state
   * @return the state with the changes
   */
  @NotNull
  LoadoutPreviewRequest applyTo(@NotNull LoadoutPreviewRequest state) {
    return new LoadoutPreviewRequest(
        applied(state.entries(), slots, SlotEntryRequest::slot),
        paint == null ? state.paintItemId() : paint.itemId(),
        applied(state.assignments(), assignments, SlotAssignmentDto::slot));
  }

  private static <V> @NotNull List<Change<V>> changes(
      @NotNull List<V> before,
      @NotNull List<V> after,
      @NotNull Function<V, String> slotOf,
      @NotNull Equality<V> equality) {
    Map<String, V> earlier = bySlot(before, slotOf);
    Map<String, V> later = bySlot(after, slotOf);
    List<Change<V>> changes = new ArrayList<>();
    earlier.forEach((key, value) -> {
      if (!later.containsKey(key)) {
        changes.add(new Change<>(slotOf.apply(value), null));
      }
    });
    later.forEach((key, value) -> {
      V former = earlier.get(key);
      if (former == null || !equality.same(former, value)) {
        changes.add(new Change<>(slotOf.apply(value), value));
      }
    });
    return List.copyOf(changes);
  }

  private static <V> @NotNull List<V> applied(
      @NotNull List<V> state,
      @NotNull List<Change<V>> changes,
      @NotNull Function<V, String> slotOf) {
    Map<String, V> bySlot = bySlot(state, slotOf);
    for (Change<V> change : changes) {
      if (change.value() == null) {
        bySlot.remove(key(change.slot()));
      } else {
        bySlot.put(key(change.slot()), change.value());
      }
    }
    return List.copyOf(bySlot.values());
  }

  private static <V> @NotNull Map<String, V> bySlot(
      @NotNull List<V> values, @NotNull Function<V, String> slotOf) {
    Map<String, V> bySlot = new LinkedHashMap<>();
    values.forEach(value -> bySlot.put(key(slotOf.apply(value)), value));
    return bySlot;
  }

  private static boolean same(@NotNull SlotEntryRequest one, @NotNull SlotEntryRequest two) {
    return Objects.equals(one.itemId(), two.itemId())
        && one.acquisition() == two.acquisition()
        && Objects.equals(one.blueprintGuid(), two.blueprintGuid())
        && qualities(one).equals(qualities(two));
  }

  /**
   * Reads the qualities of an entry, whose order means nothing.
   *
   * @param entry the entry
   * @return its qualities
   */
  private static @NotNull Set<PartQualityDto> qualities(@NotNull SlotEntryRequest entry) {
    return entry.qualities() == null ? Set.of() : Set.copyOf(entry.qualities());
  }

  /**
   * Returns what a slot's path is compared by.
   *
   * @param slot the path
   * @return the path in lower case
   */
  static @NotNull String key(@NotNull String slot) {
    return slot.toLowerCase(Locale.ROOT);
  }

  /**
   * Tells whether two states set the same on a slot.
   *
   * @param <V> what a state sets on a slot
   */
  @FunctionalInterface
  private interface Equality<V> {
    boolean same(@NotNull V one, @NotNull V two);
  }
}
