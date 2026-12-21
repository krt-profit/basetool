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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A game item of the public variant, in the shape of {@code
 * catalog-items.schema.json#/$defs/public}: each value only when the unencrypted game data attests
 * it (REQ-CATX-002, REQ-CATX-013).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null}
 * @param retired the P4K deletion of the item, or {@code null}
 * @param className the class name attested as unencrypted, or {@code null}
 * @param manufacturerBt the manufacturer's Basetool id when the link is attested as unencrypted, or
 *     {@code null}
 * @param manufacturerGuid the manufacturer's P4K GUID under the same condition, or {@code null}
 * @param type the item type attested as unencrypted, or {@code null}
 * @param subType the item sub type attested as unencrypted, or {@code null}
 * @param size the size attested as unencrypted, or {@code null}
 * @param grade the grade letter attested as unencrypted, or {@code null}
 * @param itemClass the component class attested as unencrypted, or {@code null}
 * @param mass the mass attested as unencrypted, or {@code null}
 * @param stats the P4K stat base values attested as unencrypted
 * @param defaultLoadout the default loadout ports attested as unencrypted, ordered by path
 * @param defaultMounts the default mounts attested as unencrypted
 * @param ports the declared ports attested as unencrypted, ordered by container and ordinal
 * @param tags the item's own tags when attested as unencrypted, else empty
 * @param requiredTags the tags the item requires of its port when attested as unencrypted, else
 *     empty
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogItemPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable String className,
    @Nullable UUID manufacturerBt,
    @Nullable UUID manufacturerGuid,
    @Nullable String type,
    @Nullable String subType,
    @Nullable Integer size,
    @Nullable String grade,
    @Nullable String itemClass,
    @Nullable Double mass,
    @NotNull @Unmodifiable List<ExchangeCatalogItemStatDto> stats,
    @NotNull @Unmodifiable List<ExchangeCatalogLoadoutPortPublicDto> defaultLoadout,
    @NotNull @Unmodifiable List<ExchangeCatalogItemMountDto> defaultMounts,
    @NotNull @Unmodifiable List<ExchangeCatalogItemPortDefinitionPublicDto> ports,
    @NotNull @Unmodifiable List<String> tags,
    @NotNull @Unmodifiable List<String> requiredTags,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogItemPublicDto {
    stats = List.copyOf(stats);
    defaultLoadout = List.copyOf(defaultLoadout);
    defaultMounts = List.copyOf(defaultMounts);
    ports = List.copyOf(ports);
    tags = List.copyOf(tags);
    requiredTags = List.copyOf(requiredTags);
    corrections = List.copyOf(corrections);
  }
}
