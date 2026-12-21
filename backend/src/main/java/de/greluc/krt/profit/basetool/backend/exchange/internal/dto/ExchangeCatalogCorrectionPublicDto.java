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

import java.time.Instant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The marker of a corrected value in the public variant, in the shape of {@code
 * catalog-correction.schema.json#/$defs/public} (REQ-CATX-015).
 *
 * @param pointer the JSON Pointer of the delivered field within the row
 * @param exportPath the field path through the p4kx record
 * @param index the list entry the path reaches, or {@code null}
 * @param raw the raw value of the export, a plain JSON value
 * @param since when the correction was made
 * @param state {@code ACTIVE} or {@code RAW_CHANGED}
 */
public record ExchangeCatalogCorrectionPublicDto(
    @NotNull String pointer,
    @NotNull String exportPath,
    @Nullable Integer index,
    @NotNull JsonNode raw,
    @NotNull Instant since,
    @NotNull String state) {}
