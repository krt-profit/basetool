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
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OptimisticLock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A correction of one value of the P4K export (REQ-P4K-091, ADR-0454): addressed by kind, record
 * GUID, field path and optional list index, it replaces the imported value on every APPLY until it
 * is lifted. One live correction exists per address and source. The columns an APPLY writes (the
 * raw values it saw, the last run that applied it) are excluded from the optimistic lock, so an
 * import never makes a curator's open edit stale; the reasons' earlier versions are kept on the
 * correction.
 */
@Entity
@Table(name = "p4k_correction")
@Getter
@Setter
@NoArgsConstructor
public class P4kCorrection extends AbstractEntity<UUID> {

  /** The longest reason a curator may write, per language. */
  public static final int MAX_REASON_LENGTH = 300;

  /** The longest evidence link. */
  public static final int MAX_EVIDENCE_LENGTH = 2048;

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The kind of the corrected record. */
  @Enumerated(EnumType.STRING)
  @Column(name = "kind", nullable = false, length = 32, updatable = false)
  private P4kKind kind;

  /** The P4K GUID of the corrected record. */
  @Column(name = "record_guid", nullable = false, updatable = false)
  private UUID recordGuid;

  /** The text form of the field path ({@link P4kCorrectionPath}). */
  @Column(
      name = "field_path",
      nullable = false,
      length = P4kCorrectionPath.MAX_LENGTH,
      updatable = false)
  private String fieldPath;

  /** The entry of the list the path reaches, or {@code null} for the value itself. */
  @Column(name = "list_index", updatable = false)
  @Nullable
  private Integer listIndex;

  /** Where the correction comes from. */
  @Enumerated(EnumType.STRING)
  @Column(name = "source", nullable = false, length = 16, updatable = false)
  private P4kCorrectionSource source;

  /** The corrected value as JSON; {@code null} JSON clears the value or removes a list entry. */
  @Column(name = "corrected_value", nullable = false, columnDefinition = "TEXT")
  private String correctedValue;

  /**
   * The raw value as JSON the correction stands against: the one the first applying run saw, or the
   * one an admin accepted on a review case; {@code null} before a run saw one.
   */
  @OptimisticLock(excluded = true)
  @Column(name = "raw_value", columnDefinition = "TEXT")
  @Nullable
  private String rawValue;

  /** The raw value as JSON the last applying run saw, {@code null} before one did. */
  @OptimisticLock(excluded = true)
  @Column(name = "last_seen_raw_value", columnDefinition = "TEXT")
  @Nullable
  private String lastSeenRawValue;

  /** The reason in German, mandatory for a curator's correction. */
  @Column(name = "reason_de", columnDefinition = "TEXT")
  @Nullable
  private String reasonDe;

  /** The reason in English; an scmdb correction carries scmdb's note here. */
  @Column(name = "reason_en", columnDefinition = "TEXT")
  @Nullable
  private String reasonEn;

  /** An optional link to evidence. */
  @Column(name = "evidence_url", length = MAX_EVIDENCE_LENGTH)
  @Nullable
  private String evidenceUrl;

  /** The curator who made the correction, {@code null} for the scmdb sync. */
  @Column(name = "created_by", updatable = false)
  @Nullable
  private UUID createdBy;

  /** The last applied run when the correction was made, {@code null} before the first run. */
  @Column(name = "made_against_run_id", updatable = false)
  @Nullable
  private UUID madeAgainstRunId;

  /** The positional path of a selected field in the stored record. */
  @OptimisticLock(excluded = true)
  @Column(name = "placement_path", columnDefinition = "TEXT")
  @Nullable
  private String placementPath;

  /** The last run that applied the correction and saw its raw value. */
  @OptimisticLock(excluded = true)
  @Column(name = "last_applied_run_id")
  @Nullable
  private UUID lastAppliedRunId;

  /** Whether an edited or superseded replacement still needs an APPLY that leaves it in effect. */
  @OptimisticLock(excluded = true)
  @Column(name = "replacement_pending", nullable = false)
  private boolean replacementPending;

  /** When the correction was lifted, {@code null} while it is live. */
  @Column(name = "lifted_at")
  @Nullable
  private Instant liftedAt;

  /** Who lifted it, {@code null} while live or when the scmdb sync lifted it. */
  @Column(name = "lifted_by")
  @Nullable
  private UUID liftedBy;

  /** The reasons this correction carried before, oldest first. */
  @Setter(AccessLevel.NONE)
  @ElementCollection(fetch = FetchType.LAZY)
  @CollectionTable(
      name = "p4k_correction_reason_history",
      joinColumns = @JoinColumn(name = "correction_id"))
  @OrderColumn(name = "position")
  @NotNull
  private List<P4kCorrectionReasonVersion> reasonHistory = new ArrayList<>();

  /**
   * Replaces the target while retaining the last run and its observations.
   *
   * @param replacement the canonical JSON of the new target
   * @return whether the target changed
   */
  public boolean replaceValue(@NotNull String replacement) {
    if (replacement.equals(correctedValue)) {
      return false;
    }
    correctedValue = replacement;
    replacementPending = lastAppliedRunId != null;
    return true;
  }

  /**
   * Whether the correction is live.
   *
   * @return {@code true} until it is lifted
   */
  public boolean isLive() {
    return liftedAt == null;
  }

  /**
   * Parses the field path.
   *
   * @return the path
   */
  @NotNull
  public P4kCorrectionPath path() {
    return P4kCorrectionPath.parse(fieldPath);
  }
}
