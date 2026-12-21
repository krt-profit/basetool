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
 * The marker of a corrected value in the member variant, in the shape of {@code
 * catalog-correction.schema.json#/$defs/member}: the public marker with the reason, the evidence,
 * the source and the confirming build, never the author (REQ-CATX-015).
 *
 * @param pointer the JSON Pointer of the delivered field within the row
 * @param exportPath the field path through the p4kx record
 * @param index the list entry the path reaches, or {@code null}
 * @param raw the raw value of the export, a plain JSON value
 * @param since when the correction was made
 * @param state {@code ACTIVE} or {@code RAW_CHANGED}
 * @param reason the curator's or scmdb's reason
 * @param evidence the evidence link, or {@code null}
 * @param source {@code CURATOR} or {@code SCMDB}
 * @param confirmedBuild the last build in which the raw value was seen, or {@code null} when it is
 *     unknown
 */
public record ExchangeCatalogCorrectionDto(
    @NotNull String pointer,
    @NotNull String exportPath,
    @Nullable Integer index,
    @NotNull JsonNode raw,
    @NotNull Instant since,
    @NotNull String state,
    @NotNull Reason reason,
    @Nullable String evidence,
    @NotNull String source,
    @Nullable ExchangeCatalogEntryDto.Build confirmedBuild) {

  /**
   * The reason of a correction in both languages.
   *
   * @param de the German reason, {@code null} for an scmdb correction
   * @param en the English reason, {@code null} for an scmdb correction without a note
   */
  public record Reason(@Nullable String de, @Nullable String en) {}
}
