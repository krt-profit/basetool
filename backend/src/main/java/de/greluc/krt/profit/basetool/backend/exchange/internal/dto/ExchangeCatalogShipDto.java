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
 * A ship type of the member variant, in the shape of {@code
 * catalog-ships.schema.json#/$defs/member} (REQ-CATX-024).
 *
 * @param bt the Basetool id
 * @param guid the P4K GUID, or {@code null} for a row the P4K does not know
 * @param retired why the leading source retired the row, or {@code null}
 * @param visibleInBasetool whether the Basetool shows the row: shown and not retired
 * @param sources the game sources that know the row, {@code UNKNOWN} alone when none does
 * @param className the record name, or {@code null}
 * @param name the English display name
 * @param role the English role, e.g. {@code Light Freight}, or {@code null}
 * @param career the English career, e.g. {@code Transporter}, or {@code null}
 * @param manufacturerBt the Basetool id of the manufacturer, or {@code null}
 * @param manufacturerGuid the manufacturer's P4K GUID, or {@code null}
 * @param vehicleKind {@code SPACESHIP}, {@code GROUND_VEHICLE}, {@code EXOSUIT}, {@code UNKNOWN}
 *     for a kind the wire does not name, or {@code null}
 * @param variantOfBt the Basetool id of the variant group's base, or {@code null}
 * @param variantOfGuid the P4K GUID of the variant group's base, or {@code null}
 * @param size the size class, or {@code null}
 * @param crewSize the crew the type seats, or {@code null}
 * @param mass the mass in kilograms, or {@code null}
 * @param hullHealth the hull's health, or {@code null}
 * @param cargoScu the normal cargo capacity in SCU, or {@code null}
 * @param installedScu the capacity in SCU of every cargo grid together, or {@code null}
 * @param craftingScu the storage in SCU of workbenches and fabricators, or {@code null}
 * @param miningScu the storage in SCU of mined material, or {@code null}
 * @param cargoContainerScu the container sizes in SCU the freight grids take, or {@code null}
 * @param itemPortTags the tags the type offers its item ports, or {@code null}
 * @param requiredItemTags the tags an item must carry to fit the type, or {@code null}
 * @param paints the paints that fit the type
 * @param corrections the markers of the corrected values the row carries (REQ-CATX-015)
 */
public record ExchangeCatalogShipDto(
    @NotNull UUID bt,
    @Nullable UUID guid,
    @Nullable ExchangeCatalogRetiredDto retired,
    boolean visibleInBasetool,
    @NotNull @Unmodifiable List<String> sources,
    @Nullable String className,
    @NotNull String name,
    @Nullable String role,
    @Nullable String career,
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
    @NotNull @Unmodifiable List<ExchangeCatalogCorrectionDto> corrections)
    implements ExchangeCatalogRow {

  /** Copies the lists. */
  public ExchangeCatalogShipDto {
    sources = List.copyOf(sources);
    cargoContainerScu = cargoContainerScu == null ? null : List.copyOf(cargoContainerScu);
    itemPortTags = itemPortTags == null ? null : List.copyOf(itemPortTags);
    requiredItemTags = requiredItemTags == null ? null : List.copyOf(requiredItemTags);
    paints = List.copyOf(paints);
    corrections = List.copyOf(corrections);
  }
}
