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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of one ship type the catalogue exchange delivers, each value with its own attested
 * origin; no game text other than the display name (REQ-CATX-024).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID, or {@code null} for a ship type the P4K does not know
 * @param name the English display name
 * @param className the record name ({@code class_name})
 * @param manufacturerId the Basetool id of the manufacturer ({@code manufacturer_id})
 * @param manufacturerP4kUuid the manufacturer's P4K GUID, or {@code null}
 * @param vehicleKind the {@link ShipVehicleKind} constant's name ({@code vehicle_kind})
 * @param variantOfP4kUuid the P4K GUID of the variant group's base, with the variant row's origin
 * @param variantOfId the Basetool id of the variant group's base, or {@code null} when the Basetool
 *     holds no ship type of that GUID
 * @param size the size class ({@code size_class})
 * @param crewSize the crew the type seats ({@code crew_max})
 * @param mass the mass in kilograms ({@code mass})
 * @param hullHealth the hull's health ({@code health})
 * @param cargoScu the normal cargo capacity in SCU ({@code scu}), without a value while only the
 *     installed total is known
 * @param installedScu the capacity of every cargo grid together ({@code installed_scu})
 * @param craftingScu the storage of workbenches and fabricators ({@code crafting_scu})
 * @param miningScu the storage of mined material ({@code mining_scu})
 * @param cargoContainerScu the container sizes the freight grids take ({@code cargo_container_scu})
 * @param itemPortTags the tags the type offers its item ports ({@code item_port_tags})
 * @param requiredItemTags the tags an item must carry to fit the type ({@code required_item_tags})
 * @param paints every paint that fits the type
 * @param shown whether an admin keeps the type shown
 * @param p4kDeletedAt when the P4K import last missed the type, or {@code null}
 * @param p4kHiddenAt when a review hid the type, or {@code null}
 * @param scwikiKnown whether the SC Wiki knows the type
 * @param scwikiDeletedAt when the SC Wiki dropped the type, or {@code null}
 * @param uexDeletedAt when UEX dropped the type, or {@code null}
 */
public record CatalogueShipFacts(
    @NotNull UUID id,
    @Nullable UUID p4kUuid,
    @NotNull String name,
    @NotNull CatalogueAttested<String> className,
    @NotNull CatalogueAttested<UUID> manufacturerId,
    @Nullable UUID manufacturerP4kUuid,
    @NotNull CatalogueAttested<String> vehicleKind,
    @NotNull CatalogueAttested<UUID> variantOfP4kUuid,
    @Nullable UUID variantOfId,
    @NotNull CatalogueAttested<Integer> size,
    @NotNull CatalogueAttested<Integer> crewSize,
    @NotNull CatalogueAttested<Double> mass,
    @NotNull CatalogueAttested<Double> hullHealth,
    @NotNull CatalogueAttested<BigDecimal> cargoScu,
    @NotNull CatalogueAttested<BigDecimal> installedScu,
    @NotNull CatalogueAttested<BigDecimal> craftingScu,
    @NotNull CatalogueAttested<BigDecimal> miningScu,
    @NotNull CatalogueAttested<List<Double>> cargoContainerScu,
    @NotNull CatalogueAttested<List<String>> itemPortTags,
    @NotNull CatalogueAttested<List<String>> requiredItemTags,
    @NotNull @Unmodifiable List<Paint> paints,
    boolean shown,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt,
    boolean scwikiKnown,
    @Nullable Instant scwikiDeletedAt,
    @Nullable Instant uexDeletedAt) {

  /** Copies the paints. */
  public CatalogueShipFacts {
    paints = List.copyOf(paints);
  }

  /**
   * One paint item that fits the ship type.
   *
   * @param itemId the Basetool id of the paint item
   * @param itemP4kUuid the paint item's P4K GUID, or {@code null}
   * @param origin the origin of the link; {@link P4kValueOrigin#ENCRYPTED} when unattested
   */
  public record Paint(
      @NotNull UUID itemId, @Nullable UUID itemP4kUuid, @NotNull P4kValueOrigin origin) {}
}
