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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One port of a loadout (contract, "Loadouts", "Ports"), bound to the fields the import stores or
 * counts; {@code itemClassName} and {@code dockedVehicle} are skipped.
 *
 * @param name the port name
 * @param source {@code loadout}, {@code override}, {@code port_default}, {@code unset}, {@code
 *     vehicle} or a value the game adds; read through {@link P4kClosedSet#parse} as a {@link
 *     P4kPortSource}
 * @param minSize the smallest item size the port takes, or {@code null}
 * @param maxSize the largest item size the port takes, or {@code null}
 * @param types the item types the port takes, in stored order
 * @param flags the port's flags without a leading {@code $}
 * @param mountFlags what the flags say about mounting an item, or {@code null} when the catalogue
 *     states no flags
 * @param visibility {@code visible}, {@code invisible}, {@code unspecified} or a value the import
 *     does not know, read through {@link P4kClosedSet#parse} as a {@link P4kPortVisibility}, with
 *     an origin of its own
 * @param portTags the tags the port offers, which an item's required tags must be among
 *     (REQ-P4K-102)
 * @param requiredTags the tags an item must carry to fit the port
 * @param displayNameKey the localisation key of the port's display name, or {@code null}
 * @param itemGuid the GUID of the entity the port holds by default, without a value for an empty
 *     port; {@link P4kGap#UNREADABLE} when the catalogue names one nobody can read
 * @param unresolved the code of the error that kept the attachment from being resolved, or {@code
 *     null}
 * @param ports the nested ports
 * @param origin the strictest origin of the port's own stored values, its visibility and its nested
 *     ports left out (REQ-P4K-085)
 */
public record P4kLoadoutPortDto(
    @Nullable String name,
    @Nullable String source,
    @Nullable Integer minSize,
    @Nullable Integer maxSize,
    @Nullable List<P4kPortTypeDto> types,
    @Nullable List<String> flags,
    @Nullable P4kMountFlags mountFlags,
    @NotNull P4kSourced<String> visibility,
    @Nullable List<String> portTags,
    @Nullable List<String> requiredTags,
    @Nullable String displayNameKey,
    @NotNull P4kSourced<String> itemGuid,
    @Nullable String unresolved,
    @Nullable List<P4kLoadoutPortDto> ports,
    @NotNull P4kValueOrigin origin) {}
