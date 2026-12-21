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
 * A manufacturer of the public variant, in the shape of {@code
 * catalog-manufacturers.schema.json#/$defs/public}: only values the unencrypted game data attests
 * (REQ-CATX-002, REQ-CATX-011).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null}
 * @param retired the P4K deletion of the row, or {@code null}
 * @param code the short code attested as unencrypted, or {@code null}
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogManufacturerPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable String code,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the markers. */
  public ExchangeCatalogManufacturerPublicDto {
    corrections = List.copyOf(corrections);
  }
}
