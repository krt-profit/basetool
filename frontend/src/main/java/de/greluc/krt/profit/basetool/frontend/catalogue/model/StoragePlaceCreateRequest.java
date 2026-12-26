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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code StoragePlaceCreateRequest}: a new storage place on a
 * starmap object (REQ-P4K-036).
 *
 * @param name the curated name
 * @param description the admin's description, or {@code null}
 * @param hidden whether normal dropdowns skip the place
 * @param homeLocation whether the hangar's home-location picker offers it
 * @param starmapObjectId the starmap object, whose id the place shares (REQ-P4K-115)
 * @param starmapObjectGuid the P4K GUID of that object the admin saw
 */
@DtoMirror
public record StoragePlaceCreateRequest(
    @NotBlank String name,
    @Nullable String description,
    boolean hidden,
    boolean homeLocation,
    @NotNull UUID starmapObjectId,
    @NotNull UUID starmapObjectGuid) {}
