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

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A reason a P4K correction carried before an edit replaced it (REQ-P4K-091).
 *
 * @param reasonDe the replaced German reason
 * @param reasonEn the replaced English reason
 * @param evidenceUrl the replaced evidence link
 * @param replacedAt when the edit replaced it
 * @param replacedBy who replaced it
 */
@Embeddable
public record P4kCorrectionReasonVersion(
    @Column(name = "reason_de", columnDefinition = "TEXT") @Nullable String reasonDe,
    @Column(name = "reason_en", columnDefinition = "TEXT") @Nullable String reasonEn,
    @Column(name = "evidence_url", length = P4kCorrection.MAX_EVIDENCE_LENGTH) @Nullable
        String evidenceUrl,
    @Column(name = "replaced_at", nullable = false) Instant replacedAt,
    @Column(name = "replaced_by", nullable = false) UUID replacedBy) {}
