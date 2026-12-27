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

import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A row of {@code ship_loadout_entry}, read without managing it.
 *
 * @param loadoutId the loadout
 * @param slotPath the slot's path as the catalogue spells it
 * @param itemId the part, or {@code null} for a slot the member emptied
 * @param acquisition how the member got the part, or {@code null} for an emptied slot
 * @param blueprintGuid the blueprint a crafted part was made from, or {@code null}
 * @param qualities the qualities of a crafted part that differ from 500
 */
record StoredEntry(
    @NotNull UUID loadoutId,
    @NotNull String slotPath,
    @Nullable UUID itemId,
    @Nullable Acquisition acquisition,
    @Nullable UUID blueprintGuid,
    @NotNull List<StoredQuality> qualities) {

  /**
   * Reads the row.
   *
   * @return what the member set on the slot
   */
  @NotNull
  SlotEntry entry() {
    return new SlotEntry(
        slotPath,
        itemId,
        acquisition == null
            ? null
            : new Provenance(acquisition, blueprintGuid, StoredQuality.mapOf(qualities)));
  }
}
