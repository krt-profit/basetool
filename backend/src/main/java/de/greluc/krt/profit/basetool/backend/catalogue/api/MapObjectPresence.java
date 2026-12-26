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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What decides whether the starmap shows an object (REQ-MAP-009).
 *
 * @param id the object
 * @param systemId the UEX star system it lies in, or {@code null} when none is known
 * @param visibility whether players see it
 * @param placed whether it has a position
 * @param linked whether a UEX place is linked to it
 * @param storage whether it is a storage place
 */
public record MapObjectPresence(
    @NotNull UUID id,
    @Nullable UUID systemId,
    @NotNull MapObjectVisibility visibility,
    boolean placed,
    boolean linked,
    boolean storage) {}
