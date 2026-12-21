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
 * A starmap object of the public variant, in the shape of {@code
 * catalog-starmap.schema.json#/$defs/public}: only values the unencrypted game data attests, no
 * display name (REQ-CATX-002, REQ-CATX-026).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID
 * @param retired the P4K deletion of the row, or {@code null}
 * @param className the record name attested as unencrypted, or {@code null}
 * @param recordPath the record path attested as unencrypted, or {@code null}
 * @param type the object type attested as unencrypted, or {@code null}
 * @param parentBt the parent's Basetool id attested as unencrypted, or {@code null}
 * @param parentGuid the parent's P4K GUID beside an attested parent, or {@code null}
 * @param starSystem the star system attested as unencrypted, or {@code null}
 * @param positionX the x coordinate attested as unencrypted, or {@code null}
 * @param positionY the y coordinate attested as unencrypted, or {@code null}
 * @param positionZ the z coordinate attested as unencrypted, or {@code null}
 * @param storageSlots the storage slots attested as unencrypted, or {@code null}
 * @param storageVisibleToPlayer the storage's player visibility attested as unencrypted, or {@code
 *     null}
 * @param storageLawful the storage's lawfulness attested as unencrypted, or {@code null}
 * @param storageImpoundLocation the storage's impound flag attested as unencrypted, or {@code null}
 * @param storageInventoryBt the storage object's Basetool id attested as unencrypted, or {@code
 *     null}
 * @param storageInventoryGuid the storage object's P4K GUID beside an attested one, or {@code null}
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogStarmapObjectPublicDto(
    @NotNull UUID bt,
    @NotNull UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable String className,
    @Nullable String recordPath,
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
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the list. */
  public ExchangeCatalogStarmapObjectPublicDto {
    corrections = List.copyOf(corrections);
  }
}
