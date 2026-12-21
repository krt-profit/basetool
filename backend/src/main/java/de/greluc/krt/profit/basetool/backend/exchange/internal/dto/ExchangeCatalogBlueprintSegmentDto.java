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

import org.jetbrains.annotations.Nullable;

/**
 * One value range of a recipe modifier, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/segment} (REQ-CATX-018).
 *
 * @param qualityMin the range's start quality, or {@code null}
 * @param qualityMax the range's end quality, or {@code null}
 * @param atStart the value at the start, or {@code null}
 * @param atEnd the value at the end, or {@code null}
 */
public record ExchangeCatalogBlueprintSegmentDto(
    @Nullable Double qualityMin,
    @Nullable Double qualityMax,
    @Nullable Double atStart,
    @Nullable Double atEnd) {}
