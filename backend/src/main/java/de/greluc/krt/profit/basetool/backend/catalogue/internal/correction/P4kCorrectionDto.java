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
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A P4K correction as the curator API returns it (REQ-P4K-093).
 *
 * @param id the correction
 * @param version the version a change or lift echoes
 * @param kind the record's kind
 * @param recordGuid the record's GUID
 * @param fieldPath the field path
 * @param listIndex the list entry, or {@code null}
 * @param source who made it
 * @param correctedValue the corrected value as JSON, {@code null} JSON for a removed list entry
 * @param rawValue the raw value as JSON it stands against, {@code null} before a run saw one
 * @param lastSeenRawValue the raw value as JSON the last applying run saw, or {@code null}
 * @param reasonDe the German reason, {@code null} for an scmdb correction
 * @param reasonEn the English reason
 * @param evidenceUrl the evidence link, or {@code null}
 * @param createdBy the curator who made it, {@code null} for the scmdb sync
 * @param createdAt when it was made
 * @param madeAgainstRunId the last applied run when it was made, or {@code null}
 * @param lastAppliedRunId the last run that applied it, or {@code null}
 * @param liftedAt when it was lifted, {@code null} while live
 * @param liftedBy who lifted it, or {@code null}
 * @param reasonHistory the reasons it carried before, oldest first
 */
public record P4kCorrectionDto(
    @NotNull UUID id,
    long version,
    @NotNull P4kKind kind,
    @NotNull UUID recordGuid,
    @NotNull String fieldPath,
    @Nullable Integer listIndex,
    @NotNull P4kCorrectionSource source,
    @NotNull String correctedValue,
    @Nullable String rawValue,
    @Nullable String lastSeenRawValue,
    @Nullable String reasonDe,
    @Nullable String reasonEn,
    @Nullable String evidenceUrl,
    @Nullable UUID createdBy,
    @NotNull Instant createdAt,
    @Nullable UUID madeAgainstRunId,
    @Nullable UUID lastAppliedRunId,
    @Nullable Instant liftedAt,
    @Nullable UUID liftedBy,
    @NotNull @Unmodifiable List<P4kCorrectionReasonVersion> reasonHistory) {

  /**
   * Copies the reason history.
   *
   * @param id the correction
   * @param version the version
   * @param kind the kind
   * @param recordGuid the record GUID
   * @param fieldPath the field path
   * @param listIndex the list entry
   * @param source the source
   * @param correctedValue the corrected value
   * @param rawValue the raw value
   * @param lastSeenRawValue the last seen raw value
   * @param reasonDe the German reason
   * @param reasonEn the English reason
   * @param evidenceUrl the evidence link
   * @param createdBy the curator
   * @param createdAt when it was made
   * @param madeAgainstRunId the run it was made against
   * @param lastAppliedRunId the last applying run
   * @param liftedAt when it was lifted
   * @param liftedBy who lifted it
   * @param reasonHistory the earlier reasons
   */
  public P4kCorrectionDto {
    reasonHistory = List.copyOf(reasonHistory);
  }

  /**
   * Maps a correction.
   *
   * @param correction the correction
   * @return the DTO
   */
  @NotNull
  public static P4kCorrectionDto of(@NotNull P4kCorrection correction) {
    return new P4kCorrectionDto(
        correction.getId(),
        correction.getVersion() == null ? 0 : correction.getVersion(),
        correction.getKind(),
        correction.getRecordGuid(),
        correction.getFieldPath(),
        correction.getListIndex(),
        correction.getSource(),
        correction.getCorrectedValue(),
        correction.getRawValue(),
        correction.getLastSeenRawValue(),
        correction.getReasonDe(),
        correction.getReasonEn(),
        correction.getEvidenceUrl(),
        correction.getCreatedBy(),
        correction.getCreatedAt(),
        correction.getMadeAgainstRunId(),
        correction.getLastAppliedRunId(),
        correction.getLiftedAt(),
        correction.getLiftedBy(),
        correction.getReasonHistory());
  }
}
