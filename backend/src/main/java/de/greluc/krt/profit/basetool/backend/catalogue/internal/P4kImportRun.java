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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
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
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/**
 * One successful P4K APPLY (REQ-P4K-005, ADR-0335): the Channel, the Build, the patch version and
 * its origin, the tool and export time, the uploading admin, the apply time and the completeness
 * and counts per kind. A PREVIEW writes none; runs are never pruned.
 */
@Entity
@Table(name = "p4k_import_run")
@Getter
@Setter
@NoArgsConstructor
public class P4kImportRun extends AbstractEntity<UUID> {

  private static final String PLEDGE_SOURCE = "pledge_source";
  private static final String PLEDGE_SOURCE_REVISION = "pledge_source_revision";

  /** What the columns of a run hold. */
  private static final P4kColumnLimits LIMITS = P4kColumnLimits.of(P4kImportRun.class);

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The APPLY job that wrote the run; {@code null} once the job is pruned. */
  @Column(name = "job_id")
  @Nullable
  private UUID jobId;

  /** The Channel, always {@code LIVE}. */
  @Column(name = "channel", nullable = false, length = 32)
  private String channel;

  /** {@code source.build.branch}. */
  @Column(name = "build_branch", nullable = false, length = 128)
  private String buildBranch;

  /** {@code source.build.version}, for display only. */
  @Column(name = "build_version", nullable = false, length = 64)
  private String buildVersion;

  /** {@code source.build.changeNumber} as a number; orders the runs (REQ-P4K-004). */
  @Column(name = "change_number", nullable = false)
  private long changeNumber;

  /** {@code source.build.buildId}, for equality only. */
  @Column(name = "build_id", nullable = false, length = 64)
  private String buildId;

  /** The patch version, or {@code null} when it is unknown. */
  @Column(name = "patch_version", length = 32)
  @Nullable
  private String patchVersion;

  /** Where {@link #patchVersion} comes from; {@code null} exactly when it is unknown. */
  @Enumerated(EnumType.STRING)
  @Column(name = "patch_version_origin", length = 24)
  @Nullable
  private P4kPatchVersionOrigin patchVersionOrigin;

  /** {@code source.toolVersion}, the p4kx version. */
  @Column(name = "tool_version", length = 64)
  @Nullable
  private String toolVersion;

  /** {@code source.exportedAt}, or {@code null} when it is not RFC 3339 text. */
  @Column(name = "exported_at")
  @Nullable
  private Instant exportedAt;

  /** JWT {@code sub} of the administrator who uploaded the catalogue. */
  @Column(name = "created_by", nullable = false)
  private UUID createdBy;

  /** When the APPLY ran. */
  @Column(name = "applied_at", nullable = false)
  private Instant appliedAt;

  /**
   * The share, 0 to 1, of the catalogue's items whose {@code itemClass} is {@code null}; {@code
   * null} when the catalogue lists no item (REQ-OBS-022).
   */
  @Column(name = "item_class_null_share")
  @Nullable
  private Double itemClassNullShare;

  /** The source of the pledge dataset the run read (REQ-P4K-087), or {@code null} without one. */
  @Column(name = PLEDGE_SOURCE, length = 512)
  @Nullable
  private String pledgeSource;

  /** The source revision of the pledge dataset, or {@code null}. */
  @Column(name = PLEDGE_SOURCE_REVISION, length = 100)
  @Nullable
  private String pledgeSourceRevision;

  /** The day p4kx captured the pledge dataset, or {@code null}. */
  @Column(name = "pledge_captured_on")
  @Nullable
  private LocalDate pledgeCapturedOn;

  /** The day p4kx reviewed the pledge dataset, or {@code null}. */
  @Column(name = "pledge_reviewed_on")
  @Nullable
  private LocalDate pledgeReviewedOn;

  /** The revision of the pledge dataset, or {@code null}. */
  @Column(name = "pledge_revision")
  @Nullable
  private Integer pledgeRevision;

  /** The completeness and counts per kind; read through {@link #getKinds()}. */
  @ElementCollection(fetch = FetchType.EAGER)
  @BatchSize(size = 50)
  @CollectionTable(name = "p4k_import_run_kind", joinColumns = @JoinColumn(name = "run_id"))
  @NotNull
  @Getter(AccessLevel.NONE)
  private List<P4kImportRunKind> kinds = new ArrayList<>();

  /**
   * Returns the completeness and counts per kind; they are written as a whole through {@link
   * #setKinds(List)}.
   *
   * @return an unmodifiable view of the counts per kind
   */
  @NotNull
  @UnmodifiableView
  public List<P4kImportRunKind> getKinds() {
    return Collections.unmodifiableList(kinds);
  }

  /**
   * Returns the kinds this run read completely (REQ-P4K-006).
   *
   * @return a new set of the kinds whose completeness is {@code COMPLETE}
   */
  @NotNull
  Set<P4kKind> completeKinds() {
    return kinds.stream()
        .filter(row -> row.getCompleteness() == P4kCompleteness.COMPLETE)
        .map(P4kImportRunKind::getKind)
        .collect(Collectors.toCollection(() -> EnumSet.noneOf(P4kKind.class)));
  }

  /**
   * Whether this run compared every row of a kind with its catalogue, which no run does whose
   * catalogue is partial or holds a record without a readable GUID.
   *
   * @param kind the kind
   * @return {@code false} also when the run holds no result of the kind
   */
  boolean isJudged(@NotNull P4kKind kind) {
    return kinds.stream()
        .filter(row -> row.getKind() == kind)
        .map(P4kImportRunKind::getSweep)
        .anyMatch(sweep -> sweep != null && sweep.isJudged());
  }

  /**
   * Stamps the snapshot of the pledge dataset the run read (REQ-P4K-087); a date that does not
   * parse as an ISO day and a text its column does not hold stay empty.
   *
   * @param snapshot the dataset's snapshot, or {@code null} without a dataset
   * @return this run
   */
  @NotNull
  P4kImportRun stampPledges(@Nullable P4kPledgeSnapshot snapshot) {
    if (snapshot != null) {
      pledgeSource = LIMITS.held(PLEDGE_SOURCE, snapshot.source());
      pledgeSourceRevision = LIMITS.held(PLEDGE_SOURCE_REVISION, snapshot.sourceRevision());
      pledgeCapturedOn = isoDay(snapshot.captureDate());
      pledgeReviewedOn = isoDay(snapshot.reviewedDate());
      pledgeRevision = snapshot.revision();
    }
    return this;
  }

  /**
   * Lists the texts of a snapshot that {@link #stampPledges} leaves out.
   *
   * @param snapshot the dataset's snapshot
   * @return the snapshot's fields
   */
  @NotNull
  static List<String> unheldStamps(@NotNull P4kPledgeSnapshot snapshot) {
    List<String> unheld = new ArrayList<>();
    if (!LIMITS.holds(PLEDGE_SOURCE, snapshot.source())) {
      unheld.add("source");
    }
    if (!LIMITS.holds(PLEDGE_SOURCE_REVISION, snapshot.sourceRevision())) {
      unheld.add("sourceRevision");
    }
    return unheld;
  }

  /**
   * Whether the run read a pledge dataset and stamped its snapshot (REQ-P4K-087).
   *
   * @return {@code true} when any part of the stamp is set
   */
  public boolean hasPledgeStamp() {
    return pledgeSource != null
        || pledgeSourceRevision != null
        || pledgeCapturedOn != null
        || pledgeReviewedOn != null
        || pledgeRevision != null;
  }

  /**
   * Reads an ISO day.
   *
   * @param text the text, or {@code null}
   * @return the day, or {@code null} when absent or malformed
   */
  @Nullable
  private static LocalDate isoDay(@Nullable String text) {
    if (text == null) {
      return null;
    }
    try {
      return LocalDate.parse(text.strip());
    } catch (DateTimeParseException _) {
      return null;
    }
  }
}
