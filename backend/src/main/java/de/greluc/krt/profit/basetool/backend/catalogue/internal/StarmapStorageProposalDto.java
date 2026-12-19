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
 * A storage place the game's player storage proposes on a starmap object (REQ-P4K-086). The names
 * are game texts and reach admins only.
 *
 * @param id the object
 * @param guid the object's P4K GUID
 * @param className the Record name, or {@code null}
 * @param type the object's type, or {@code null}
 * @param starSystem the folder of its star system, or {@code null}
 * @param name the English P4K name, or {@code null}
 * @param nameDe the German P4K name, or {@code null}
 * @param hiddenInStarmap whether the object is not visible (REQ-P4K-038) and is proposed because
 *     the game hides it in the starmap while it places it in a live star system
 * @param storage the registration that proposes the place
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
    @NotNull StarmapStorageDto storage,
    @NotNull @Unmodifiable List<StarmapObjectRefDto> sharedBy) {}
