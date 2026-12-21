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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One stat modifier of a blueprint's recipe, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/modifier} (REQ-CATX-018).
 *
 * @param propertyGuid the {@code gameplayProperties} GUID, or {@code null}
 * @param propertyKey the stat key, or {@code null}; always {@code null} in the public variant
 * @param valueKind {@code MULTIPLIER} or {@code ADDITIVE}, or {@code null}
 * @param qualityMin the lowest quality, or {@code null}
 * @param qualityMax the highest quality, or {@code null}
 * @param atMinQuality the value at the lowest quality, or {@code null}
 * @param atMaxQuality the value at the highest quality, or {@code null}
 * @param segments the value ranges of a modifier with several, else empty
 */
public record ExchangeCatalogBlueprintModifierDto(
    @Nullable UUID propertyGuid,
    @Nullable String propertyKey,
    @Nullable String valueKind,
    @Nullable Double qualityMin,
    @Nullable Double qualityMax,
    @Nullable Double atMinQuality,
    @Nullable Double atMaxQuality,
    @NotNull @Unmodifiable List<ExchangeCatalogBlueprintSegmentDto> segments) {

  /** Copies the lists. */
  public ExchangeCatalogBlueprintModifierDto {
    segments = List.copyOf(segments);
  }
}
