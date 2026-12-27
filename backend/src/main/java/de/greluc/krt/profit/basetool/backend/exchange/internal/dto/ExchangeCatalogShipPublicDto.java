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

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A ship type of the public variant, in the shape of {@code
 * catalog-ships.schema.json#/$defs/public}: only values the unencrypted game data attests, no
 * display name (REQ-CATX-002, REQ-CATX-024).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null}
 * @param retired the P4K deletion of the row, or {@code null}
 * @param className the record name attested as unencrypted, or {@code null}
 * @param manufacturerBt the manufacturer's Basetool id attested as unencrypted, or {@code null}
 * @param manufacturerGuid the manufacturer's P4K GUID beside an attested manufacturer, or {@code
 *     null}
 * @param vehicleKind the vehicle kind attested as unencrypted, {@code UNKNOWN} for a kind the wire
 *     does not name, or {@code null}
 * @param variantOfBt the base's Basetool id beside an attested variant link, or {@code null}
 * @param variantOfGuid the base's P4K GUID attested as unencrypted, or {@code null}
 * @param size the size class attested as unencrypted, or {@code null}
 * @param crewSize the crew size attested as unencrypted, or {@code null}
 * @param mass the mass attested as unencrypted, or {@code null}
 * @param hullHealth the hull's health attested as unencrypted, or {@code null}
 * @param cargoScu the normal cargo capacity attested as unencrypted, or {@code null}
 * @param installedScu the capacity of every cargo grid attested as unencrypted, or {@code null}
 * @param craftingScu the workbench storage attested as unencrypted, or {@code null}
 * @param miningScu the mining storage attested as unencrypted, or {@code null}
 * @param cargoContainerScu the container sizes attested as unencrypted, or {@code null}
 * @param itemPortTags the item port tags attested as unencrypted, or {@code null}
 * @param requiredItemTags the required item tags attested as unencrypted, or {@code null}
 * @param paints the paints whose link is attested as unencrypted
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogShipPublicDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    @Nullable String className,
    @Nullable UUID manufacturerBt,
    @Nullable UUID manufacturerGuid,
    @Nullable String vehicleKind,
    @Nullable UUID variantOfBt,
    @Nullable UUID variantOfGuid,
    @Nullable Integer size,
    @Nullable Integer crewSize,
    @Nullable Double mass,
    @Nullable Double hullHealth,
    @Nullable BigDecimal cargoScu,
    @Nullable BigDecimal installedScu,
    @Nullable BigDecimal craftingScu,
    @Nullable BigDecimal miningScu,
    @Nullable List<Double> cargoContainerScu,
    @Nullable List<String> itemPortTags,
    @Nullable List<String> requiredItemTags,
    @NotNull @Unmodifiable List<ExchangeCatalogShipPaintDto> paints,
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionPublicDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogShipPublicDto {
    cargoContainerScu = cargoContainerScu == null ? null : List.copyOf(cargoContainerScu);
    itemPortTags = itemPortTags == null ? null : List.copyOf(itemPortTags);
    requiredItemTags = requiredItemTags == null ? null : List.copyOf(requiredItemTags);
    paints = List.copyOf(paints);
    corrections = List.copyOf(corrections);
  }
}
