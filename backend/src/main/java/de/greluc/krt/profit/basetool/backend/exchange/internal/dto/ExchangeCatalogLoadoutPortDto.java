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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One port of an item's own default loadout in the member variant, in the shape of {@code
 * catalog-items.schema.json#/$defs/port} (REQ-CATX-013).
 *
 * @param path the port names from the tree's root down to the port, joined with {@code /}
 * @param minSize the smallest item size the port takes, or {@code null}
 * @param maxSize the largest item size the port takes, or {@code null}
 * @param types the item types the port takes, each {@code Type} or {@code Type.SubType}
 * @param flags the port's flags without a leading {@code $}
 * @param itemBt the Basetool id of the item the port holds by default, or {@code null}
 * @param itemGuid the GUID of the entity the port holds by default, or {@code null} when empty
 * @param slotKind the kind of loadout slot the port is, absent when a loadout does not offer it
 */
public record ExchangeCatalogLoadoutPortDto(
    @NotNull String path,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @NotNull @Unmodifiable List<String> types,
    @NotNull @Unmodifiable List<String> flags,
    @Nullable UUID itemBt,
    @Nullable UUID itemGuid,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable LoadoutSlotKind slotKind) {

  /** Copies the types and flags. */
  public ExchangeCatalogLoadoutPortDto {
    types = List.copyOf(types);
    flags = List.copyOf(flags);
  }
}
