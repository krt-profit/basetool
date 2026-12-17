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
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A ship of the catalogue, with the fields the import writes or decides on; each stored value
 * carries its origin (REQ-P4K-085).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param name the localised name
 * @param description the localised description, a game text
 * @param manufacturerGuid the GUID of the manufacturer
 * @param playability {@code player}, {@code ai}, {@code mission}, {@code special}, another value or
 *     {@code null}; read through {@link P4kClosedSet#parse} as a {@link P4kShipPlayability}
 * @param variantOf the GUID of the base of the ship's variant group, absent for a base and an
 *     ungrouped ship
 * @param role the localised role
 * @param career the localised career
 * @param crewSize the crew size
 * @param mass the hull mass in kilograms
 * @param hullHealth the hull hit points
 * @param size the item size of the attach definition
 * @param vehicleKind {@code spaceship}, {@code groundVehicle} or another value; read as a {@link
 *     P4kVehicleKind}
 * @param itemPortTags the tags the vehicle gives its own ports (p4kx {@code itemPortTags}), in
 *     catalogue order without repeats; empty when the vehicle declares none, absent when the
 *     catalogue cannot read them
 * @param requiredItemTags the tags the vehicle requires of the items on its own ports (p4kx {@code
 *     requiredItemTags}), in the same form
 * @param cargoScu the cargo capacity in SCU, a lower bound unless {@code cargoComplete} is {@code
 *     true}
 * @param cargoComplete whether the catalogue states the cargo total complete ({@code
 *     cargo.scuComplete}), or {@code null} when it does not say
 * @param cargoContainerScu the container sizes in SCU the ship's cargo grids take, ascending; empty
 *     for a ship without a grid that holds containers, absent when the catalogue cannot tell
 *     (REQ-P4K-104)
 * @param insurance the insurance facts, or {@code null}
 * @param fuel the fuel capacity the import derives from the default loadout, {@link
 *     P4kShipFuel#UNSTATED} until it does
 */
public record P4kShipDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable P4kLocalisedText name,
    @Nullable P4kLocalisedText description,
    @NotNull P4kSourced<String> manufacturerGuid,
    @Nullable String playability,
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
    @NotNull P4kSourced<List<Double>> cargoContainerScu,
    @Nullable P4kShipInsurance insurance,
    @With @NotNull P4kShipFuel fuel)
    implements P4kRecord {}
