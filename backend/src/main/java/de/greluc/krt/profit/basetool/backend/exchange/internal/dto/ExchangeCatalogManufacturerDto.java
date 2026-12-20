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
 * A manufacturer of the member variant, in the shape of {@code
 * catalog-manufacturers.schema.json#/$defs/member} (REQ-CATX-011).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null} for a row the P4K does not know
 * @param retired why the leading source retired the row, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the row: neither hidden nor retired
 * @param sources the game sources that know the row, {@code UNKNOWN} alone when none does
 * @param code the short code, or {@code null}
 * @param name the English name, or {@code null}
 * @param itemManufacturer whether the row makes items, or {@code null} when unknown
 * @param vehicleManufacturer whether the row makes vehicles, or {@code null} when unknown
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogManufacturerDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @Nullable String code,
    @Nullable String name,
    @Nullable Boolean itemManufacturer,
    @Nullable Boolean vehicleManufacturer,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogManufacturerDto {
    sources = List.copyOf(sources);
    corrections = List.copyOf(corrections);
  }
}
