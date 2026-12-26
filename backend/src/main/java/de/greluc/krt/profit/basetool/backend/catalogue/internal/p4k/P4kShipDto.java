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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A ship of the catalogue, with the fields the import writes or decides on; each stored value
 * carries its origin (REQ-P4K-085); the import sets the fuel through the {@code withFuel} copy
 * Lombok generates.
 *
 * <dl>
 *   <dt>{@code guid}
 *   <dd>the Record GUID
 *   <dt>{@code className}
 *   <dd>the Record name
 *   <dt>{@code recordPath}
 *   <dd>the record path without {@code .xml}
 *   <dt>{@code identityOrigin}
 *   <dd>the origin of the GUID, the class name and the record path
 *   <dt>{@code name}
 *   <dd>the localised name
 *   <dt>{@code description}
 *   <dd>the localised description, a game text
 *   <dt>{@code manufacturerGuid}
 *   <dd>the GUID of the manufacturer
 *   <dt>{@code playability}
 *   <dd>{@code player}, {@code ai}, {@code mission}, {@code special}, another value, or none with
 *       the reason; read through {@link P4kClosedSet#parse} as a {@link P4kShipPlayability}
 *   <dt>{@code variantOf}
 *   <dd>the GUID of the base of the ship's variant group, absent for a base and an ungrouped ship
 *   <dt>{@code role}
 *   <dd>the localised role
 *   <dt>{@code career}
 *   <dd>the localised career
 *   <dt>{@code crewSize}
 *   <dd>the crew size
 *   <dt>{@code mass}
 *   <dd>the hull mass in kilograms
 *   <dt>{@code hullHealth}
 *   <dd>the hull hit points
 *   <dt>{@code size}
 *   <dd>the item size of the attach definition
 *   <dt>{@code vehicleKind}
 *   <dd>{@code spaceship}, {@code groundVehicle} or another value; read as a {@link P4kVehicleKind}
 *   <dt>{@code itemPortTags}
 *   <dd>the tags the vehicle gives its own ports (p4kx {@code itemPortTags}), in catalogue order
 *       without repeats; empty when the vehicle declares none, absent when the catalogue cannot
 *       read them
 *   <dt>{@code requiredItemTags}
 *   <dd>the tags the vehicle requires of the items on its own ports (p4kx {@code
 *       requiredItemTags}), in the same form
 *   <dt>{@code cargoScu}
 *   <dd>the cargo capacity in SCU, a lower bound unless {@code cargoComplete} is {@code true}
 *   <dt>{@code cargoComplete}
 *   <dd>whether the catalogue states the cargo total complete ({@code cargo.scuComplete}), or
 *       {@code null} when it does not say
 *   <dt>{@code freight}
 *   <dd>the ship's freight capacity (REQ-P4K-031)
 *   <dt>{@code cargoContainerScu}
 *   <dd>the container sizes in SCU the ship's cargo grids take, ascending; empty for a ship without
 *       a grid that holds containers, absent when the catalogue cannot tell (REQ-P4K-104)
 *   <dt>{@code powerPools}
 *   <dd>the ship's power pools, or {@code null} when the catalogue lists none (REQ-P4K-119)
 *   <dt>{@code insurance}
 *   <dd>the insurance facts
 *   <dt>{@code fuel}
 *   <dd>the fuel capacity the import derives from the default loadout, {@link P4kShipFuel#UNSTATED}
 *       until it does
 * </dl>
 */
public record P4kShipDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable P4kLocalisedText name,
    @Nullable P4kLocalisedText description,
    @NotNull P4kSourced<String> manufacturerGuid,
    @NotNull P4kSourced<String> playability,
    @NotNull P4kSourced<String> variantOf,
    @Nullable P4kLocalisedText role,
    @Nullable P4kLocalisedText career,
    @NotNull P4kSourced<Integer> crewSize,
    @NotNull P4kSourced<Double> mass,
    @NotNull P4kSourced<Double> hullHealth,
    @NotNull P4kSourced<Integer> size,
    @NotNull P4kSourced<String> vehicleKind,
    @NotNull P4kSourced<List<String>> itemPortTags,
    @NotNull P4kSourced<List<String>> requiredItemTags,
    @NotNull P4kSourced<Double> cargoScu,
    @Nullable Boolean cargoComplete,
    @NotNull P4kShipFreight freight,
    @NotNull P4kSourced<List<Double>> cargoContainerScu,
    @Nullable P4kComponentValue<ShipPowerPools> powerPools,
    @NotNull P4kShipInsurance insurance,
    @With @NotNull P4kShipFuel fuel)
    implements P4kRecord {

  /**
   * Tells whether the ship is no variant of another one.
   *
   * @return {@code true} for a base and an ungrouped ship; {@code false} for a variant and for a
   *     ship whose {@code variantOf} cannot be read
   */
  public boolean headsGroup() {
    return variantOf.value() == null && variantOf.gap() != P4kGap.UNREADABLE;
  }
}
