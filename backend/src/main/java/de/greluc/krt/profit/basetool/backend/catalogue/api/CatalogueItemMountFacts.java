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

/**
 * How often a vehicle's default loadout mounts an item (REQ-P4K-084, REQ-CATX-013).
 *
 * @param vehicleGuid the vehicle's P4K GUID
 * @param editable the mounts on a port flagged editable
 * @param fixed the mounts on a port flagged uneditable
 * @param origin the origin of the counts; {@link P4kValueOrigin#ENCRYPTED} when unattested
 */
public record CatalogueItemMountFacts(
    @NotNull UUID vehicleGuid, int editable, int fixed, @NotNull P4kValueOrigin origin) {}
