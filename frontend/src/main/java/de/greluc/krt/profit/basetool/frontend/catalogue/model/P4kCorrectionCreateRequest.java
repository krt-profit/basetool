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

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A curator's new correction of one P4K value (REQ-P4K-093), relayed to the backend.
 *
 * @param kind the record's kind
 * @param recordGuid the record's GUID
 * @param fieldPath the field path in the p4kx record, at most {@value #PATH_MAX_LENGTH} characters
 * @param listIndex the list entry to replace or remove, or {@code null} for the value itself
 * @param correctedValue the corrected value as JSON; JSON {@code null} at a list index removes the
 *     entry
 * @param reasonDe the reason in German, one line of at most {@value #REASON_MAX_LENGTH} characters
 * @param reasonEn the reason in English, one line of at most {@value #REASON_MAX_LENGTH} characters
 * @param evidenceUrl an optional http(s) evidence link of at most {@value #EVIDENCE_MAX_LENGTH}
 *     characters
 */
@DtoMirror
public record P4kCorrectionCreateRequest(
    @NotNull @BackendEnumAsString String kind,
    @NotNull UUID recordGuid,
    @NotBlank @Size(max = P4kCorrectionCreateRequest.PATH_MAX_LENGTH) String fieldPath,
    @Nullable @PositiveOrZero Integer listIndex,
    @NotBlank String correctedValue,
    @NotBlank @Size(max = P4kCorrectionCreateRequest.REASON_MAX_LENGTH) String reasonDe,
    @NotBlank @Size(max = P4kCorrectionCreateRequest.REASON_MAX_LENGTH) String reasonEn,
    @Nullable @Size(max = P4kCorrectionCreateRequest.EVIDENCE_MAX_LENGTH) String evidenceUrl) {

  /** The longest field path in characters, as the backend accepts it. */
  public static final int PATH_MAX_LENGTH = 255;

  /** The longest reason in characters, as the backend accepts it. */
  public static final int REASON_MAX_LENGTH = 300;

  /** The longest evidence link in characters, as the backend accepts it. */
  public static final int EVIDENCE_MAX_LENGTH = 2048;
}
