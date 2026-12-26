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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A storage place proposed on a starmap object, by the game's player storage or by the live UEX
 * cities and space stations linked to it (REQ-P4K-086). {@code name} and {@code nameDe} are game
 * texts and reach admins only.
 *
 * @param id the object
 * @param guid the object's P4K GUID
 * @param className the Record name, or {@code null}
 * @param type the object's type, or {@code null}
 * @param starSystem the folder of its star system, or {@code null}
 * @param name the English P4K name, or {@code null}
 * @param nameDe the German P4K name, or {@code null}
 * @param hiddenInStarmap whether the object is not visible (REQ-P4K-038)
 * @param storage the object's own registration, or {@code null} when the game registers no player
 *     storage there
 * @param uexPlaces the live UEX cities and space stations linked to the object, a city first
 * @param sharedBy the objects whose storage this object holds, ordered by name
 */
public record StarmapStorageProposalDto(
    @NotNull UUID id,
    @NotNull UUID guid,
    @Nullable String className,
    @Nullable String type,
    @Nullable String starSystem,
    @Nullable String name,
    @Nullable String nameDe,
    boolean hiddenInStarmap,
    @Nullable StarmapStorageDto storage,
    @NotNull @Unmodifiable List<StarmapUexPlaceDto> uexPlaces,
    @NotNull @Unmodifiable List<StarmapObjectRefDto> sharedBy) {}
