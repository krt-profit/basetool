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
 * A blueprint of the public variant, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/public}: only values the unencrypted game data attests
 * (REQ-CATX-002, REQ-CATX-018).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null}
 * @param retired the P4K deletion of the row, or {@code null}
 * @param key the record's class name attested as unencrypted, or {@code null}
 * @param itemBt the produced item's Basetool id attested as unencrypted, or {@code null}
 * @param itemGuid the produced item's P4K GUID attested as unencrypted, or {@code null}
 * @param categoryBt the blueprint category's Basetool id attested as unencrypted, or {@code null}
 * @param categoryGuid the blueprint category's P4K GUID beside an attested category, or {@code
 *     null}
 * @param craftTimeSeconds the craft time attested as unencrypted, or {@code null}
 * @param availableByDefault the default availability attested as unencrypted, or {@code null}
 * @param dismantleTimeSeconds the dismantle time attested as unencrypted, or {@code null}
 * @param dismantleEfficiency the dismantle efficiency attested as unencrypted, or {@code null}
 * @param recipe the recipe when attested as unencrypted, without stat keys and Basetool links, or
 *     {@code null}
 * @param dismantleReturns the dismantle returns when attested as unencrypted, without Basetool
 *     links, else empty
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogBlueprintPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable String key,
    @Nullable UUID itemBt,
    @Nullable UUID itemGuid,
    @Nullable UUID categoryBt,
    @Nullable UUID categoryGuid,
    @Nullable Integer craftTimeSeconds,
    @Nullable Boolean availableByDefault,
    @Nullable Integer dismantleTimeSeconds,
    @Nullable Double dismantleEfficiency,
    @Nullable ExchangeCatalogBlueprintRecipeDto recipe,
    @NotNull @Unmodifiable List<ExchangeCatalogBlueprintReturnDto> dismantleReturns,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogBlueprintPublicDto {
    dismantleReturns = List.copyOf(dismantleReturns);
    corrections = List.copyOf(corrections);
  }
}
