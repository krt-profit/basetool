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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One default cargo container of a resource type, in the shape of {@code
 * catalog-commodities.schema.json#/$defs/cargoContainer} (REQ-CATX-019).
 *
 * @param slot the container size slot, e.g. {@code oneSCU}
 * @param entityClassGuid the GUID of the container's entity class, or {@code null}
 */
public record ExchangeCatalogCargoContainerDto(
    @NotNull String slot, @Nullable UUID entityClassGuid) {}
