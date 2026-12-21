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
 * The resource type of a commodity row, in the shape of {@code
 * catalog-commodities.schema.json#/$defs/resourceType} (REQ-CATX-019).
 *
 * @param bt the resource type's Basetool id
 * @param guid the resource type's P4K GUID
 * @param className the record name, or {@code null}
 * @param validateDefaultCargoBox whether the game checks the default cargo box, or {@code null}
 * @param cargoContainers the default cargo containers, in the catalogue's order
 */
public record ExchangeCatalogResourceTypeDto(
    @NotNull UUID bt,
    @NotNull UUID guid,
    @Nullable String className,
    @Nullable Boolean validateDefaultCargoBox,
    @NotNull @Unmodifiable List<ExchangeCatalogCargoContainerDto> cargoContainers) {

  /** Copies the containers. */
  public ExchangeCatalogResourceTypeDto {
    cargoContainers = List.copyOf(cargoContainers);
  }
}
