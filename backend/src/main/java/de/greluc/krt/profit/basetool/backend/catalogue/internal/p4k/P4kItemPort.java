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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One port an item's definition declares, from {@code configurations.itemPorts} (REQ-P4K-112).
 *
 * @param container the {@code componentOrdinal} of the port container that declares the port
 * @param ordinal the {@code portOrdinal}, the port's place in its container
 * @param name the port name as the catalogue spells it; names can repeat within an item
 * @param displayName the resolved display name, or {@code null} when the port names none or the
 *     text tables lack it
 * @param minSize the smallest item size the port takes, or {@code null} for no lower limit
 * @param maxSize the largest item size the port takes, or {@code null} for no upper limit
 * @param types the item types the port takes, in catalogue order
 * @param flags the port's flags without a leading {@code $}, in catalogue order
 * @param portTags the tags the port offers, as the catalogue spells them
 * @param requiredTags the tags an item must carry to fit the port, as the catalogue spells them
 * @param origin the strictest origin of the port's stored cells, joined with its display name's
 *     (REQ-P4K-085)
 */
public record P4kItemPort(
    int container,
    int ordinal,
    @NotNull String name,
    @Nullable P4kLocalisedText displayName,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @NotNull @Unmodifiable List<P4kPortTypeDto> types,
    @NotNull @Unmodifiable List<String> flags,
    @NotNull @Unmodifiable List<String> portTags,
    @NotNull @Unmodifiable List<String> requiredTags,
    @NotNull P4kValueOrigin origin) {

  /** Copies the lists. */
  public P4kItemPort {
    types = List.copyOf(types);
    flags = List.copyOf(flags);
    portTags = List.copyOf(portTags);
    requiredTags = List.copyOf(requiredTags);
  }
}
