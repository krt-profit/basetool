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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The scmdb correction set the Basetool applies for the LIVE channel and how its last read went
 * (REQ-P4K-097): one row, written by every read; the applied set changes only when a read finds the
 * file of the imported build.
 */
@Entity
@Table(name = "p4k_scmdb_state")
@Getter
@Setter
@NoArgsConstructor
public class ScmdbState extends AbstractEntity<UUID> {

  /** The channel of the one row. */
  public static final String LIVE = "LIVE";

  /** The surrogate key. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** Always {@link #LIVE}. */
  @Column(name = "channel", nullable = false, length = 16, updatable = false)
  private String channel = LIVE;

  /** The applied set's build as scmdb names it, {@code null} before the first set. */
  @Column(name = "set_version", length = ScmdbVersion.MAX_LENGTH)
  @Nullable
  private String setVersion;

  /** The applied set's P4 change number, {@code null} before the first set. */
  @Column(name = "set_change_number")
  @Nullable
  private Long setChangeNumber;

  /** When the applied set was read. */
  @Column(name = "set_read_at")
  @Nullable
  private Instant setReadAt;

  /** The applied set's file as published, {@code null} before the first set. */
  @Column(name = "set_json", columnDefinition = "TEXT")
  @Nullable
  private String setJson;

  /** The applied set's blueprint entries. */
  @Column(name = "blueprint_records", nullable = false)
  private int blueprintRecords;

  /** The applied set's pool entries, stored and counted only. */
  @Column(name = "blueprint_pools", nullable = false)
  private int blueprintPools;

  /** The applied set's entity entries. */
  @Column(name = "entities", nullable = false)
  private int entities;

  /** The applied set's contract entries, stored and counted only. */
  @Column(name = "contracts", nullable = false)
  private int contracts;

  /** The P4 change number the last read looked for. */
  @Column(name = "build_change_number")
  @Nullable
  private Long buildChangeNumber;

  /** When the last read ran. */
  @Column(name = "last_attempt_at")
  @Nullable
  private Instant lastAttemptAt;

  /** How the last read ended. */
  @Enumerated(EnumType.STRING)
  @Column(name = "last_outcome", length = 32)
  @Nullable
  private ScmdbOutcome lastOutcome;

  /** When a read last reached scmdb and decoded what it found. */
  @Column(name = "last_success_at")
  @Nullable
  private Instant lastSuccessAt;

  /** Since when the applied set is not the one of the build last looked for. */
  @Column(name = "mismatch_since")
  @Nullable
  private Instant mismatchSince;

  /**
   * Stores a set as the applied one.
   *
   * @param set the set
   * @param now the read time
   */
  void apply(@NotNull ScmdbSet set, @NotNull Instant now) {
    setVersion = set.version().text();
    setChangeNumber = set.version().changeNumber();
    setReadAt = now;
    setJson = set.json();
    blueprintRecords = set.issues().count(ScmdbSection.BLUEPRINT_RECORD);
    blueprintPools = set.issues().count(ScmdbSection.BLUEPRINT_POOL);
    entities = set.issues().count(ScmdbSection.ENTITY);
    contracts = set.issues().count(ScmdbSection.CONTRACT);
  }

  /**
   * Records how a read for a build ended and whether the applied set now matches it.
   *
   * @param changeNumber the build's P4 change number
   * @param outcome how the read ended
   * @param now the read time
   */
  void attempted(long changeNumber, @NotNull ScmdbOutcome outcome, @NotNull Instant now) {
    buildChangeNumber = changeNumber;
    lastAttemptAt = now;
    lastOutcome = outcome;
    if (outcome != ScmdbOutcome.FAILED) {
      lastSuccessAt = now;
    }
    if (setChangeNumber != null && setChangeNumber == changeNumber) {
      mismatchSince = null;
    } else if (mismatchSince == null) {
      mismatchSince = now;
    }
  }

  /**
   * Counts the applied set's entries of a section.
   *
   * @param section the section
   * @return the count
   */
  public int count(@NotNull ScmdbSection section) {
    return switch (section) {
      case BLUEPRINT_RECORD -> blueprintRecords;
      case BLUEPRINT_POOL -> blueprintPools;
      case ENTITY -> entities;
      case CONTRACT -> contracts;
    };
  }
}
