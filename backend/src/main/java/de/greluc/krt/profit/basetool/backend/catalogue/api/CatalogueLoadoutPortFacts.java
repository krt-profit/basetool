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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One port of an item's own default loadout, without its display name (REQ-P4K-101, REQ-CATX-013).
 *
 * @param path the port names from the tree's root down to this port, joined with {@code /}
 * @param minSize the smallest item size the port takes, or {@code null} when the game data gives
 *     none
 * @param maxSize the largest item size the port takes, or {@code null} when the game data gives
 *     none
 * @param types the item types the port takes, each {@code Type} or {@code Type.SubType}
 * @param flags the port's flags without a leading {@code $}
 * @param itemId the item row the port holds by default, or {@code null}
 * @param itemGuid the GUID of the entity the port holds by default, or {@code null} when empty
 * @param slotKind the kind of slot a loadout offers the port as (REQ-LOADOUT-029), or {@code null}
 *     when it takes no slot entry
 * @param origin the strictest origin of the port's values; {@link P4kValueOrigin#ENCRYPTED} when
 *     unattested
 */
public record CatalogueLoadoutPortFacts(
    @NotNull String path,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @NotNull @Unmodifiable List<String> types,
    @NotNull @Unmodifiable List<String> flags,
    @Nullable UUID itemId,
    @Nullable UUID itemGuid,
    @Nullable LoadoutSlotKind slotKind,
    @NotNull P4kValueOrigin origin) {

  /** Copies the types and flags. */
  public CatalogueLoadoutPortFacts {
    types = List.copyOf(types);
    flags = List.copyOf(flags);
  }
}
