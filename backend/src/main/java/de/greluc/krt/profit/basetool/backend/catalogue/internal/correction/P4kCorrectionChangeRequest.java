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

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jetbrains.annotations.Nullable;

/**
 * A curator's change of a live correction's value, reasons or evidence (REQ-P4K-092).
 *
 * @param correctedValue the corrected value as JSON
 * @param reasonDe the reason in German, one sentence
 * @param reasonEn the reason in English, one sentence
 * @param evidenceUrl an optional evidence link
 * @param version the correction's version the curator saw
 */
public record P4kCorrectionChangeRequest(
    @NotBlank String correctedValue,
    @NotBlank @Size(max = P4kCorrection.MAX_REASON_LENGTH) String reasonDe,
    @NotBlank @Size(max = P4kCorrection.MAX_REASON_LENGTH) String reasonEn,
    @Nullable @Size(max = P4kCorrection.MAX_EVIDENCE_LENGTH) String evidenceUrl,
    @NotNull Long version) {}
