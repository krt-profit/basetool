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
 * One resource group ({@code material_category}) on a commodity's path to its root group
 * (REQ-CATX-019).
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID, or {@code null} for a group an admin made
 * @param className the group's record name ({@code class_name})
 * @param parentOrigin the attested origin of the link to its parent ({@code parent_id})
 */
public record CatalogueResourceGroupFacts(
    @NotNull UUID id,
    @Nullable UUID p4kUuid,
    @NotNull CatalogueAttested<String> className,
    @NotNull P4kValueOrigin parentOrigin) {}
