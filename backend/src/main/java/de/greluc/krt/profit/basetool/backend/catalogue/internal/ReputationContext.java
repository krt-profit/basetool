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
 * A reputation context of the P4K catalogue ({@code reputationContexts}): the scopes the game shows
 * for a faction and the one it shows first; keyed by its P4K GUID, no other source lists it
 * (REQ-P4K-089).
 */
@Entity
@Table(name = "reputation_context")
@Getter
@Setter
@NoArgsConstructor
public class ReputationContext extends AbstractEntity<UUID> implements P4kKeyedRow {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The P4K GUID, the context's identity. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", nullable = false, unique = true)
  private UUID p4kUuid;

  /** The Record name without its type. */
  @Column(name = "class_name", nullable = false)
  private String className;

  /** The scope key the game sorts the context's factions by, or {@code null}. */
  @Column(name = "sort_order_scope")
  @Nullable
  private String sortOrderScope;

  /**
   * The {@link ReputationScope} the game shows first, or {@code null} when the record names none or
   * the catalogue does not list it.
   */
  @Column(name = "primary_scope_id")
  @Nullable
  private UUID primaryScopeId;

  /**
   * The {@link ReputationScope} ids the context shows, in the catalogue's order; a scope the
   * catalogue does not list is left out.
   */
  @ElementCollection
  @CollectionTable(
      name = "reputation_context_scope",
      joinColumns = @JoinColumn(name = "context_id"))
  @OrderColumn(name = "position")
  @Column(name = "scope_id", nullable = false)
  private @NotNull List<UUID> scopeIds = new ArrayList<>();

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

  /** When the P4K sweep found the context gone from a complete catalogue, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_deleted_at")
  @Nullable
  private Instant p4kDeletedAt;

  /** When an admin hid the context through a P4K review case, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_hidden_at")
  @Nullable
  private Instant p4kHiddenAt;

  /** The P4K import run that last matched this context, or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;
}
