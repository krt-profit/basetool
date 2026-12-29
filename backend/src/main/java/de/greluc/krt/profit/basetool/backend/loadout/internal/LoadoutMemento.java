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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemName;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * The loadouts of a deleted ship as the undo of its deletion reads them back (REQ-LOADOUT-019). The
 * private notes are left out.
 *
 * @param loadouts the ship's loadouts, oldest first
 */
record LoadoutMemento(@NotNull @Unmodifiable List<Kept> loadouts) {

  /**
   * Copies the list.
   *
   * @param loadouts the ship's loadouts
   */
  LoadoutMemento {
    loadouts = List.copyOf(loadouts);
  }

  /**
   * One loadout.
   *
   * @param id the loadout's id, or {@code null} in a memento that kept none
   * @param counters its counters, or {@code null} without a complete set
   * @param name the name
   * @param erkulUrl the Erkul link, or {@code null}
   * @param paintItemId the paint, or {@code null} for the factory one
   * @param buildVersion the Build of the last save, or {@code null}
   * @param activeSince when it was marked active, or {@code null} when it was not
   * @param entries the slots it sets
   * @param assignments the weapon assignments it sets
   * @param itemNames what the parts and the paint are called; empty in a memento without
   */
  record Kept(
      @Nullable UUID id,
      @Nullable @JsonDeserialize(using = LoadoutState.CounterReader.class) LoadoutCounters counters,
      @NotNull String name,
      @Nullable String erkulUrl,
      @Nullable UUID paintItemId,
      @Nullable String buildVersion,
      @Nullable Instant activeSince,
      @NotNull @Unmodifiable List<SlotEntryRequest> entries,
      @NotNull @Unmodifiable List<SlotAssignmentDto> assignments,
      @NotNull @Unmodifiable List<ItemName> itemNames) {

    /**
     * Copies the lists; absent names read as none.
     *
     * @param id the loadout's id
     * @param counters its counters
     * @param name the name
     * @param erkulUrl the Erkul link
     * @param paintItemId the paint
     * @param buildVersion the Build of the last save
     * @param activeSince when it was marked active
     * @param entries the slots it sets
     * @param assignments the weapon assignments it sets
     * @param itemNames the names of the items
     */
    Kept {
      entries = List.copyOf(entries);
      assignments = List.copyOf(assignments);
      itemNames = List.copyOf(Objects.requireNonNullElse(itemNames, List.of()));
    }
  }
}
