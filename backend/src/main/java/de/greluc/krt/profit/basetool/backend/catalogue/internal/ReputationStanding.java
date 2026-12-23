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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Comparator;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A reputation standing of the P4K catalogue ({@code reputationStandings}), one rung of a scope's
 * ladder, keyed by its P4K GUID; no other source lists it (REQ-P4K-089).
 */
@Entity
@Table(name = "reputation_standing")
@Getter
@Setter
@NoArgsConstructor
public class ReputationStanding extends AbstractEntity<UUID> implements P4kKeyedRow {

  /**
   * Orders a ladder by the reputation at which its standings begin; one without a value comes last.
   */
  static final Comparator<ReputationStanding> LOWEST_FIRST =
      Comparator.comparing(
          ReputationStanding::getMinReputation, Comparator.nullsLast(Comparator.naturalOrder()));

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The P4K GUID, the standing's identity. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", nullable = false, unique = true)
  private UUID p4kUuid;

  /** The Record name without its type. */
  @Column(name = "class_name", nullable = false)
  private String className;

  /** The Record's own {@code name}, e.g. {@code Neutral}, or {@code null}. */
  @Column(name = "record_name")
  @Nullable
  private String recordName;

  /** The English display name, a game text, or {@code null} while the game localises none. */
  @Column(name = "name", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String name;

  /** The German display name, a game text, or {@code null} while the game localises none. */
  @Column(name = "name_de", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String nameDe;

  /** The English text of the perks the standing unlocks, a game text, or {@code null}. */
  @Column(name = "perk_description", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String perkDescription;

  /** The German text of the perks the standing unlocks, a game text, or {@code null}. */
  @Column(name = "perk_description_de", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String perkDescriptionDe;

  /** The reputation value at which the standing begins, or {@code null}. */
  @Column(name = "min_reputation")
  @Nullable
  private Long minReputation;

  /** Whether a player needs a gate mission to pass beyond the standing, or {@code null}. */
  @Column(name = "gated")
  @Nullable
  private Boolean gated;

  /** The reputation the standing drifts by per drift period, or {@code null}. */
  @Column(name = "drift_reputation")
  @Nullable
  private Long driftReputation;

  /** The drift period in hours, or {@code null}. */
  @Column(name = "drift_time_hours")
  @Nullable
  private Double driftTimeHours;

  /** The origins of the values the P4K import attested in this row's columns (REQ-P4K-085). */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "p4k_value_origins", columnDefinition = "jsonb", nullable = false)
  @NotNull
  private P4kValueOrigins p4kValueOrigins = P4kValueOrigins.NONE;

  /** The last P4K match. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_synced_at")
  @Nullable
  private Instant p4kSyncedAt;

  /** When the P4K sweep found the standing gone from a complete catalogue, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_deleted_at")
  @Nullable
  private Instant p4kDeletedAt;

  /** When an admin hid the standing through a P4K review case, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_hidden_at")
  @Nullable
  private Instant p4kHiddenAt;

  /** The P4K import run that last matched this standing, or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;
}
