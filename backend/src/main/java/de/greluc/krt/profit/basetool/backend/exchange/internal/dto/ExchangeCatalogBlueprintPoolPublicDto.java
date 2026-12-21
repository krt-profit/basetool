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
 * A blueprint pool of the public variant, in the shape of {@code
 * catalog-blueprint-pools.schema.json#/$defs/public} (REQ-CATX-020).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID
 * @param retired {@code P4K_DELETED} with its time, or {@code null}
 * @param className the record name when attested unencrypted, else {@code null}
 * @param totalWeight the total weight when attested unencrypted, else {@code null}
 * @param slots the slots attested unencrypted, in the catalogue's order
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogBlueprintPoolPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable String className,
    @Nullable Double totalWeight,
    @NotNull @Unmodifiable List<ExchangeCatalogBlueprintPoolSlotDto> slots,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogBlueprintPoolPublicDto {
    slots = List.copyOf(slots);
    corrections = List.copyOf(corrections);
  }
}
