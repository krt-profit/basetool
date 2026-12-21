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
 * A blueprint of the member variant, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/member} (REQ-CATX-018).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null} for a row the P4K does not know
 * @param retired why the leading source retired the row, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the row: not retired
 * @param sources the game sources that know the row, {@code UNKNOWN} alone when none does
 * @param key the record's class name, or the SC Wiki's key, or {@code null}
 * @param name the English display name of the produced item, or {@code null}
 * @param itemBt the produced item's Basetool id, or {@code null}
 * @param itemGuid the produced item's P4K GUID, or {@code null}
 * @param categoryBt the blueprint category's Basetool id, or {@code null}
 * @param categoryGuid the blueprint category's P4K GUID, or {@code null}
 * @param craftTimeSeconds the craft time in seconds, or {@code null}
 * @param availableByDefault whether every player holds the blueprint, or {@code null}
 * @param dismantleTimeSeconds the dismantle time in seconds, or {@code null}
 * @param dismantleEfficiency the dismantle efficiency, or {@code null}
 * @param recipe the stored recipe, or {@code null} without one
 * @param dismantleReturns the dismantle returns, in stored order
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogBlueprintDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @Nullable String key,
    @Nullable String name,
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
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogBlueprintDto {
    sources = List.copyOf(sources);
    dismantleReturns = List.copyOf(dismantleReturns);
    corrections = List.copyOf(corrections);
  }
}
