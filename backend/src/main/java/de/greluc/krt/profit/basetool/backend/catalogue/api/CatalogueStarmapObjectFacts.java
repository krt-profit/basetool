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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The facts of one starmap object the catalogue exchange delivers, each value with its own attested
 * origin; no game text, no raw admin column (REQ-CATX-026).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID
 * @param className the record name ({@code class_name})
 * @param recordPath the record's path in the archive ({@code record_path})
 * @param type the object type's name, e.g. {@code Planet} ({@code type})
 * @param parentId the Basetool id of the parent object ({@code parent_id})
 * @param parentP4kUuid the parent object's P4K GUID, or {@code null}
 * @param starSystem the star system folder that places the object ({@code star_system})
 * @param positionX the x coordinate in metres ({@code position_x})
 * @param positionY the y coordinate in metres ({@code position_y})
 * @param positionZ the z coordinate in metres ({@code position_z})
 * @param storageSlots the slots of the storage registration ({@code storage_slots})
 * @param storageVisibleToPlayer whether a player sees the storage ({@code
 *     storage_visible_to_player})
 * @param storageLawful whether the storage is lawful ({@code storage_lawful})
 * @param storageImpoundLocation whether the storage is an impound ({@code
 *     storage_impound_location})
 * @param storageInventoryId the Basetool id of the object whose storage this one uses ({@code
 *     storage_inventory_id})
 * @param storageInventoryP4kUuid that object's P4K GUID, or {@code null}
 * @param visible whether the Basetool's starmap shows the object (REQ-P4K-038)
 * @param adminHidden whether an admin's override hides the object
 * @param p4kDeletedAt when the P4K import last missed the object, or {@code null}
 * @param p4kHiddenAt when a P4K review hid the object, or {@code null}
 */
public record CatalogueStarmapObjectFacts(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull CatalogueAttested<String> className,
    @NotNull CatalogueAttested<String> recordPath,
    @NotNull CatalogueAttested<String> type,
    @NotNull CatalogueAttested<UUID> parentId,
    @Nullable UUID parentP4kUuid,
    @NotNull CatalogueAttested<String> starSystem,
    @NotNull CatalogueAttested<Double> positionX,
    @NotNull CatalogueAttested<Double> positionY,
    @NotNull CatalogueAttested<Double> positionZ,
    @NotNull CatalogueAttested<Integer> storageSlots,
    @NotNull CatalogueAttested<Boolean> storageVisibleToPlayer,
    @NotNull CatalogueAttested<Boolean> storageLawful,
    @NotNull CatalogueAttested<Boolean> storageImpoundLocation,
    @NotNull CatalogueAttested<UUID> storageInventoryId,
    @Nullable UUID storageInventoryP4kUuid,
    boolean visible,
    boolean adminHidden,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt) {}
