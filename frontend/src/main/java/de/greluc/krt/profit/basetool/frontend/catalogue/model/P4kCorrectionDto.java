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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code P4kCorrectionDto}: one correction of a P4K value
 * (REQ-P4K-093). Ids, enums and timestamps are carried as strings; values are JSON text.
 *
 * @param id the correction id
 * @param version the version a change, lift or scmdb disable echoes
 * @param kind the record's kind
 * @param recordGuid the record's GUID
 * @param fieldPath the field path
 * @param listIndex the list entry, or {@code null}
 * @param source {@code CURATOR} or {@code SCMDB}
 * @param correctedValue the corrected value as JSON
 * @param rawValue the raw value as JSON it stands against, or {@code null}
 * @param lastSeenRawValue the raw value as JSON the last applying run saw, or {@code null}
 * @param reasonDe the German reason, {@code null} for an scmdb correction
 * @param reasonEn the English reason, scmdb's note for an scmdb correction
 * @param evidenceUrl the evidence link, or {@code null}
 * @param createdBy the curator who made it, {@code null} for the scmdb sync
 * @param createdAt ISO-8601 instant it was made
 * @param madeAgainstRunId the last applied run when it was made, or {@code null}
 * @param lastAppliedRunId the last run that applied it, or {@code null}
 * @param liftedAt ISO-8601 instant it was lifted, {@code null} while live
 * @param liftedBy who lifted it, or {@code null}
 * @param reasonHistory the reasons it carried before, oldest first
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DtoMirror
public record P4kCorrectionDto(
    String id,
    long version,
    @BackendEnumAsString String kind,
    String recordGuid,
    String fieldPath,
    @Nullable Integer listIndex,
    @BackendEnumAsString String source,
    String correctedValue,
    @Nullable String rawValue,
    @Nullable String lastSeenRawValue,
    @Nullable String reasonDe,
    @Nullable String reasonEn,
    @Nullable String evidenceUrl,
    @Nullable String createdBy,
    String createdAt,
    @Nullable String madeAgainstRunId,
    @Nullable String lastAppliedRunId,
    @Nullable String liftedAt,
    @Nullable String liftedBy,
    List<P4kCorrectionReasonVersion> reasonHistory) {

  /**
   * A reason the correction carried before an edit replaced it.
   *
   * @param reasonDe the replaced German reason, or {@code null}
   * @param reasonEn the replaced English reason, or {@code null}
   * @param evidenceUrl the replaced evidence link, or {@code null}
   * @param replacedAt ISO-8601 instant the edit replaced it
   * @param replacedBy who replaced it
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record P4kCorrectionReasonVersion(
      @Nullable String reasonDe,
      @Nullable String reasonEn,
      @Nullable String evidenceUrl,
      String replacedAt,
      String replacedBy) {}
}
