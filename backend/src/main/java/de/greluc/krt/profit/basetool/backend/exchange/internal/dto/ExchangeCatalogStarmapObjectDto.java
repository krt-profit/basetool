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
 * A starmap object of the member variant, in the shape of {@code
 * catalog-starmap.schema.json#/$defs/member} (REQ-CATX-026).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID
 * @param retired why the P4K retired the row, or {@code null}
 * @param visibleInBasetool whether the Basetool's starmap shows the object
 * @param sources the game sources that know the row
 * @param className the record name, or {@code null}
 * @param recordPath the record's path in the archive, or {@code null}
 * @param name the English display name, or {@code null}
 * @param type the object type, e.g. {@code Planet}, or {@code null}
 * @param parentBt the Basetool id of the parent object, or {@code null}
 * @param parentGuid the parent object's P4K GUID, or {@code null}
 * @param starSystem the star system folder that places the object, or {@code null}
 * @param positionX the x coordinate in metres, or {@code null}
 * @param positionY the y coordinate in metres, or {@code null}
 * @param positionZ the z coordinate in metres, or {@code null}
 * @param storageSlots the slots of the storage registration, or {@code null}
 * @param storageVisibleToPlayer whether a player sees the storage, or {@code null}
 * @param storageLawful whether the storage is lawful, or {@code null}
 * @param storageImpoundLocation whether the storage is an impound, or {@code null}
 * @param storageInventoryBt the Basetool id of the object whose storage this one uses, or {@code
 *     null}
 * @param storageInventoryGuid that object's P4K GUID, or {@code null}
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogStarmapObjectDto(
    @NotNull UUID bt,
    @NotNull UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @Nullable String className,
    @Nullable String recordPath,
    @Nullable String name,
    @Nullable String type,
    @Nullable UUID parentBt,
    @Nullable UUID parentGuid,
    @Nullable String starSystem,
    @Nullable Double positionX,
    @Nullable Double positionY,
    @Nullable Double positionZ,
    @Nullable Integer storageSlots,
    @Nullable Boolean storageVisibleToPlayer,
    @Nullable Boolean storageLawful,
    @Nullable Boolean storageImpoundLocation,
    @Nullable UUID storageInventoryBt,
    @Nullable UUID storageInventoryGuid,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogStarmapObjectDto {
    sources = List.copyOf(sources);
    corrections = List.copyOf(corrections);
  }
}
