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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A curator's new correction of one P4K value (REQ-P4K-093).
 *
 * @param kind the record's kind
 * @param recordGuid the record's GUID
 * @param fieldPath the field path in the p4kx record
 * @param listIndex the list entry to replace or remove, or {@code null} for the value itself
 * @param correctedValue the corrected value as JSON; JSON {@code null} at a list index removes the
 *     entry
 * @param reasonDe the reason in German, one sentence
 * @param reasonEn the reason in English, one sentence
 * @param evidenceUrl an optional evidence link
 */
public record P4kCorrectionCreateRequest(
    @NotNull P4kKind kind,
    @NotNull UUID recordGuid,
    @NotBlank @Size(max = P4kCorrectionPath.MAX_LENGTH) String fieldPath,
    @Nullable @PositiveOrZero Integer listIndex,
    @NotBlank String correctedValue,
    @NotBlank @Size(max = P4kCorrection.MAX_REASON_LENGTH) String reasonDe,
    @NotBlank @Size(max = P4kCorrection.MAX_REASON_LENGTH) String reasonEn,
    @Nullable @Size(max = P4kCorrection.MAX_EVIDENCE_LENGTH) String evidenceUrl) {}
