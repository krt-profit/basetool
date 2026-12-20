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

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of one game item the catalogue exchange delivers, each displayed value with its own
 * attested origin; game texts are not among them (REQ-CATX-013, ADR-0344).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID, or {@code null} for an item the P4K does not know
 * @param className the class name ({@code class_name})
 * @param name the English name ({@code name})
 * @param manufacturerId the manufacturer's Basetool id ({@code manufacturer_id})
 * @param manufacturerP4kUuid the manufacturer's P4K GUID, or {@code null}
 * @param type the item type ({@code wiki_type})
 * @param subType the item sub type ({@code wiki_sub_type})
 * @param size the size ({@code size_class})
 * @param grade the grade letter ({@code grade})
 * @param itemClass the {@link ShipComponentClass} constant's name ({@code item_class})
 * @param mass the mass ({@code mass})
 * @param kind the {@link GameItemKind} constant's name
 * @param p4kDeletedAt when the P4K import last missed the item, or {@code null}
 * @param p4kHiddenAt when a review hid the item, or {@code null}
 * @param uexDeletedAt when UEX dropped the item, or {@code null}
 * @param scwikiDeletedAt when the SC Wiki dropped the item, or {@code null}
 * @param scwikiSyncedAt when the SC Wiki sync last wrote the item, or {@code null} when it never
 *     did
 * @param unobtainableSince since when an admin marks the item unobtainable (REQ-P4K-048), or {@code
 *     null}
 * @param stats the stored stat base values, ordered by property and source
 * @param defaultLoadout the ports of the item's own default loadout, ordered by path
 * @param defaultMounts the item's default mounts per vehicle, ordered by the vehicle GUID's text
 * @param ports the ports the item's definition declares, ordered by container and ordinal
 * @param tags the tags the item's attachment carries, empty when none are stored
 * @param requiredTags the tags the item's attachment requires, empty when none are stored
 * @param tagOrigin the origin of both tag lists; {@link P4kValueOrigin#ENCRYPTED} when unattested
 *     or none are stored
 */
public record CatalogueItemFacts(
    @NotNull UUID id,
    @Nullable UUID p4kUuid,
    @NotNull CatalogueAttested<String> className,
    @NotNull CatalogueAttested<String> name,
    @NotNull CatalogueAttested<UUID> manufacturerId,
    @Nullable UUID manufacturerP4kUuid,
    @NotNull CatalogueAttested<String> type,
    @NotNull CatalogueAttested<String> subType,
    @NotNull CatalogueAttested<Integer> size,
    @NotNull CatalogueAttested<String> grade,
    @NotNull CatalogueAttested<String> itemClass,
    @NotNull CatalogueAttested<Double> mass,
    @NotNull String kind,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt,
    @Nullable Instant uexDeletedAt,
    @Nullable Instant scwikiDeletedAt,
    @Nullable Instant scwikiSyncedAt,
    @Nullable Instant unobtainableSince,
    @NotNull @Unmodifiable List<CatalogueItemStatValue> stats,
    @NotNull @Unmodifiable List<CatalogueLoadoutPortFacts> defaultLoadout,
    @NotNull @Unmodifiable List<CatalogueItemMountFacts> defaultMounts,
    @NotNull @Unmodifiable List<CatalogueItemPortFacts> ports,
    @NotNull @Unmodifiable List<String> tags,
    @NotNull @Unmodifiable List<String> requiredTags,
    @NotNull P4kValueOrigin tagOrigin) {

  /** Copies the lists. */
  public CatalogueItemFacts {
    stats = List.copyOf(stats);
    defaultLoadout = List.copyOf(defaultLoadout);
    defaultMounts = List.copyOf(defaultMounts);
    ports = List.copyOf(ports);
    tags = List.copyOf(tags);
    requiredTags = List.copyOf(requiredTags);
  }
}
