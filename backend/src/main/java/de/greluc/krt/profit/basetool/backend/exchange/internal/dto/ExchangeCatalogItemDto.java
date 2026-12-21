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

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A game item of the member variant, in the shape of {@code
 * catalog-items.schema.json#/$defs/member} (REQ-CATX-013).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null} for an item the P4K does not know
 * @param retired why the leading source retired the item, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the item: not retired
 * @param sources the game sources that know the item, {@code UNKNOWN} alone when none does
 * @param className the class name, or {@code null}
 * @param name the English name, or {@code null}
 * @param manufacturerBt the manufacturer's Basetool id, or {@code null}
 * @param manufacturerGuid the manufacturer's P4K GUID, or {@code null}
 * @param type the item type, or {@code null}
 * @param subType the item sub type, or {@code null}
 * @param size the size, or {@code null}
 * @param grade the grade letter, or {@code null}
 * @param itemClass the component class such as {@code MILITARY}, or {@code null}
 * @param mass the mass, or {@code null}
 * @param kind the Basetool's item kind such as {@code VEHICLE_ITEM}
 * @param unobtainableSince since when an admin marks the item unobtainable, or {@code null}
 * @param stats the stat base values
 * @param defaultLoadout the ports of the item's own default loadout, ordered by path
 * @param defaultMounts the item's default mounts per vehicle
 * @param ports the ports the item declares, ordered by container and ordinal
 * @param tags the item's own tags
 * @param requiredTags the tags the item requires of the port it is mounted on
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogItemDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @Nullable String className,
    @Nullable String name,
    @Nullable UUID manufacturerBt,
    @Nullable UUID manufacturerGuid,
    @Nullable String type,
    @Nullable String subType,
    @Nullable Integer size,
    @Nullable String grade,
    @Nullable String itemClass,
    @Nullable Double mass,
    @NotNull String kind,
    @Nullable Instant unobtainableSince,
    @NotNull @Unmodifiable List<ExchangeCatalogItemStatDto> stats,
    @NotNull @Unmodifiable List<ExchangeCatalogLoadoutPortDto> defaultLoadout,
    @NotNull @Unmodifiable List<ExchangeCatalogItemMountDto> defaultMounts,
    @NotNull @Unmodifiable List<ExchangeCatalogItemPortDefinitionDto> ports,
    @NotNull @Unmodifiable List<String> tags,
    @NotNull @Unmodifiable List<String> requiredTags,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogItemDto {
    sources = List.copyOf(sources);
    stats = List.copyOf(stats);
    defaultLoadout = List.copyOf(defaultLoadout);
    defaultMounts = List.copyOf(defaultMounts);
    ports = List.copyOf(ports);
    tags = List.copyOf(tags);
    requiredTags = List.copyOf(requiredTags);
    corrections = List.copyOf(corrections);
  }
}
