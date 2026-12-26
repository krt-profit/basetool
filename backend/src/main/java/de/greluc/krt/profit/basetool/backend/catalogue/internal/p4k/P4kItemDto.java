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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An item of the catalogue, with the fields the import writes or decides on; each stored value
 * carries its origin (REQ-P4K-085).
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param name the localised name
 * @param description the localised description, a game text
 * @param type the {@code AttachDef.Type}, e.g. {@code PowerPlant}
 * @param subType the {@code AttachDef.SubType}
 * @param size the {@code AttachDef.Size}
 * @param grade the raw {@code AttachDef.Grade} integer
 * @param itemClass {@code Civilian}, {@code Competition}, {@code Industrial}, {@code Military},
 *     {@code Stealth} or another value; its null share per run is a monitoring gauge (REQ-OBS-022)
 * @param mass the mass in kilograms
 * @param manufacturerGuid the GUID of the manufacturer
 * @param playability {@code player}, {@code mission}, {@code special}, another value or {@code
 *     null}; read through {@link P4kClosedSet#parse} as a {@link P4kItemPlayability}
 * @param stats the stat blocks the blueprint stat base values come from (REQ-P4K-030), or {@code
 *     null} for an item without one
 * @param defaultMounts the item's default mounts per vehicle (REQ-P4K-084), or {@code null} when
 *     the item's cell holds no value
 * @param fuelCapacityScu the capacity in SCU of a fuel tank's resource containers (REQ-P4K-100);
 *     the absent value when a container states no readable capacity, {@code null} when the
 *     catalogue lists no container of the item
 * @param tags the tags of the item's attachment (REQ-P4K-102), missing when the catalogue does not
 *     state both the carried and the required tags
 * @param miningLaser the values of the item's mining laser component (REQ-P4K-105), or {@code null}
 *     when the catalogue lists no mining laser of the item
 * @param facts the item facts of its shield generator, quantum drive or suit armour (REQ-P4K-111),
 *     or {@code null} when the catalogue states none
 * @param ports the ports the item's definition declares (REQ-P4K-112), or {@code null} when the
 *     catalogue lists no port container of the item
 * @param loadoutValues the values a ship loadout adds up (REQ-P4K-119)
 */
public record P4kItemDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable P4kLocalisedText name,
    @Nullable P4kLocalisedText description,
    @NotNull P4kSourced<String> type,
    @NotNull P4kSourced<String> subType,
    @NotNull P4kSourced<Integer> size,
    @NotNull P4kSourced<Integer> grade,
    @NotNull P4kSourced<String> itemClass,
    @NotNull P4kSourced<Double> mass,
    @NotNull P4kSourced<String> manufacturerGuid,
    @Nullable String playability,
    @Nullable P4kItemStats stats,
    @Nullable P4kDefaultMounts defaultMounts,
    @Nullable P4kSourced<Double> fuelCapacityScu,
    @NotNull P4kSourced<P4kItemTags> tags,
    @Nullable P4kMiningLaser miningLaser,
    @Nullable P4kItemFacts facts,
    @Nullable P4kItemPorts ports,
    @NotNull P4kItemLoadoutValues loadoutValues)
    implements P4kRecord {}
