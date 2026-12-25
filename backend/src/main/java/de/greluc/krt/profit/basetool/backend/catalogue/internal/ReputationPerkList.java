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
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A perk list of the P4K catalogue ({@code definitions.reputationPerks}): the rewards a faction
 * grants at a standing of a scope; keyed by its P4K GUID, no other source lists it (REQ-P4K-090).
 */
@Entity
@Table(name = "reputation_perk_list")
@Getter
@Setter
@NoArgsConstructor
public class ReputationPerkList extends AbstractEntity<UUID> implements P4kKeyedRow {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The P4K GUID, the list's identity. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", nullable = false, unique = true)
  private UUID p4kUuid;

  /** The Record name without its type. */
  @Column(name = "class_name", nullable = false)
  private String className;

  /** The perks, in the catalogue's order; an entry without a perk is left out. */
  @ElementCollection
  @CollectionTable(
      name = "reputation_perk",
      joinColumns = @JoinColumn(name = "reputation_perk_list_id"))
  @OrderColumn(name = "position")
  private @NotNull List<ReputationPerk> perks = new ArrayList<>();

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

  /** When the P4K sweep found the list gone from a complete catalogue, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_deleted_at")
  @Nullable
  private Instant p4kDeletedAt;

  /** When an admin hid the list through a P4K review case, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_hidden_at")
  @Nullable
  private Instant p4kHiddenAt;

  /** The P4K import run that last matched this list, or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;

  @Override
  public void withdrawP4kOrigins() {
    P4kKeyedRow.super.withdrawP4kOrigins();
    perks =
        P4kEntryOrigins.withdrawn(
            perks, ReputationPerk::p4kValueOrigin, ReputationPerk::withP4kValueOrigin);
  }
}
