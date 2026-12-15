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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How a correction appears in the audit trail (REQ-AUDIT-001): its record and field as the subject,
 * its address, source and the lengths of its reasons as the details, never a reason's text.
 */
public final class P4kCorrectionAudit {

  /** Non-instantiable. */
  private P4kCorrectionAudit() {}

  /**
   * Labels a correction: its record GUID and field.
   *
   * @param correction the correction
   * @return the label
   */
  @NotNull
  public static String subject(@NotNull P4kCorrection correction) {
    return correction.getRecordGuid() + " " + P4kCorrectionOverlay.field(correction);
  }

  /**
   * Describes a correction: its address, source and the reasons' lengths.
   *
   * @param correction the correction
   * @return the details
   */
  @NotNull
  public static AuditDetails details(@NotNull P4kCorrection correction) {
    return AuditDetails.of("kind", correction.getKind().name())
        .with("fieldPath", correction.getFieldPath())
        .with("listIndex", correction.getListIndex())
        .with("source", correction.getSource().name())
        .with("reasonDeLength", length(correction.getReasonDe()))
        .with("reasonEnLength", length(correction.getReasonEn()))
        .with("evidence", correction.getEvidenceUrl() != null);
  }

  /**
   * Counts a text's characters.
   *
   * @param text the text, or {@code null}
   * @return its length, 0 for none
   */
  public static int length(@Nullable String text) {
    return text == null ? 0 : text.length();
  }
}
