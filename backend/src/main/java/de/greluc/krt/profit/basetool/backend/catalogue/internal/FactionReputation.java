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
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A faction reputation of the P4K catalogue ({@code factionReputations}): a faction as the game
 * rates a player's standing with it, with its context, its allies and enemies, its hostility and
 * alliance thresholds and its perk lists; keyed by its P4K GUID, no other source lists it
 * (REQ-P4K-089, REQ-P4K-090).
 */
@Entity
@Table(name = "faction_reputation")
@Getter
@Setter
@NoArgsConstructor
public class FactionReputation extends AbstractEntity<UUID> implements P4kKeyedRow {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The P4K GUID, the faction reputation's identity. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", nullable = false, unique = true)
  private UUID p4kUuid;

  /** The Record name without its type. */
  @Column(name = "class_name", nullable = false)
  private String className;

  /** The Record's own {@code name}, or {@code null}. */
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

  /** Whether the faction is lawful, or {@code null} when the record states none. */
  @Column(name = "lawful")
  @Nullable
  private Boolean lawful;

  /** Whether the faction is one of non-player characters, or {@code null}. */
  @Column(name = "npc")
  @Nullable
  private Boolean npc;

  /**
   * The {@link ReputationContext} the game shows the faction in, or {@code null} when the record
   * names none or the catalogue does not list it.
   */
  @Column(name = "context_id")
  @Nullable
  private UUID contextId;

  /** The standing from which the faction turns hostile, or {@code null} when it states none. */
  @Embedded
  @AttributeOverride(name = "sourceType", column = @Column(name = "hostility_source_type"))
  @AttributeOverride(name = "scopeId", column = @Column(name = "hostility_scope_id"))
  @AttributeOverride(name = "standingId", column = @Column(name = "hostility_standing_id"))
  @Nullable
  private FactionStandingRule hostility;

  /** The standing from which the faction counts a player as allied, or {@code null}. */
  @Embedded
  @AttributeOverride(name = "sourceType", column = @Column(name = "allied_source_type"))
  @AttributeOverride(name = "scopeId", column = @Column(name = "allied_scope_id"))
  @AttributeOverride(name = "standingId", column = @Column(name = "allied_standing_id"))
  @Nullable
  private FactionStandingRule allied;

  /**
   * The allied {@link FactionReputation} ids, in the catalogue's order; a faction the catalogue
   * does not list is left out.
   */
  @ElementCollection
  @CollectionTable(
      name = "faction_reputation_ally",
      joinColumns = @JoinColumn(name = "faction_reputation_id"))
  @OrderColumn(name = "position")
  @Column(name = "ally_id", nullable = false)
  private @NotNull List<UUID> allyIds = new ArrayList<>();

  /**
   * The enemy {@link FactionReputation} ids, in the catalogue's order; a faction the catalogue does
   * not list is left out.
   */
  @ElementCollection
  @CollectionTable(
      name = "faction_reputation_enemy",
      joinColumns = @JoinColumn(name = "faction_reputation_id"))
  @OrderColumn(name = "position")
  @Column(name = "enemy_id", nullable = false)
  private @NotNull List<UUID> enemyIds = new ArrayList<>();

  /**
   * The {@link ReputationScope} ids released contracts grant the faction's reputation in, in GUID
   * order; a scope the catalogue does not list is left out.
   */
  @ElementCollection
  @CollectionTable(
      name = "faction_reputation_earned_scope",
      joinColumns = @JoinColumn(name = "faction_reputation_id"))
  @OrderColumn(name = "position")
  @Column(name = "scope_id", nullable = false)
  private @NotNull List<UUID> earnedScopeIds = new ArrayList<>();

  /**
   * The {@link ReputationPerkList} ids the faction rewards from, in the catalogue's order; a list
   * the catalogue does not list is left out.
   */
  @ElementCollection
  @CollectionTable(
      name = "faction_reputation_perk_list",
      joinColumns = @JoinColumn(name = "faction_reputation_id"))
  @OrderColumn(name = "position")
  @Column(name = "perk_list_id", nullable = false)
  private @NotNull List<UUID> perkListIds = new ArrayList<>();

  /** The linked UEX {@link Faction}, read only: {@link FactionReputationRepository} writes it. */
  @Column(name = "uex_faction_id", insertable = false, updatable = false)
  @Setter(AccessLevel.NONE)
  @Nullable
  private UUID uexFactionId;

  /**
   * Whether an admin set or cleared the UEX faction link, read only: {@link
   * FactionReputationRepository} writes it.
   */
  @Column(name = "uex_faction_link_manual", insertable = false, updatable = false)
  @Setter(AccessLevel.NONE)
  private boolean uexFactionLinkManual;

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

  /** When the P4K sweep found the faction gone from a complete catalogue, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_deleted_at")
  @Nullable
  private Instant p4kDeletedAt;

  /** When an admin hid the faction through a P4K review case, or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_hidden_at")
  @Nullable
  private Instant p4kHiddenAt;

  /** The P4K import run that last matched this faction, or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;
}
