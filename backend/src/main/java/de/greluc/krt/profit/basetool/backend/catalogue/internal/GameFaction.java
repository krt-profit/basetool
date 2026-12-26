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
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * A faction of the P4K catalogue ({@code definitions.factions}): how the game's actors of the
 * faction behave towards a player, its allies and enemies and the faction reputation that rates a
 * player's standing with it; keyed by its P4K GUID, no other source lists it (REQ-P4K-090).
 */
@Entity
@Table(name = "game_faction")
@Getter
@Setter
@NoArgsConstructor
public class GameFaction extends AbstractEntity<UUID> implements P4kKeyedRow {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The P4K GUID, the faction's identity. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", nullable = false, unique = true)
  private UUID p4kUuid;

  /** The Record name without its type. */
  @Column(name = "class_name", nullable = false)
  private String className;

  /** The English display name, a public name of the game, or {@code null} while it names none. */
  @Column(name = "name", columnDefinition = "TEXT")
  @Nullable
  private String name;

  /** The German display name, a public name of the game, or {@code null} while it names none. */
  @Column(name = "name_de", columnDefinition = "TEXT")
  @Nullable
  private String nameDe;

  /** The faction type, or {@code null} when the record states none the Basetool knows. */
  @Column(name = "faction_type", length = 32)
  @Enumerated(EnumType.STRING)
  @Nullable
  private GameFactionType factionType;

  /** The reaction to a stranger, or {@code null} when the record states none the Basetool knows. */
  @Column(name = "default_reaction", length = 32)
  @Enumerated(EnumType.STRING)
  @Nullable
  private GameFactionReaction defaultReaction;

  /** Whether the faction may arrest a player, or {@code null}. */
  @Column(name = "able_to_arrest")
  @Nullable
  private Boolean ableToArrest;

  /** Whether the faction acts on trespass in lawful space, or {@code null}. */
  @Column(name = "polices_lawful_trespass")
  @Nullable
  private Boolean policesLawfulTrespass;

  /** Whether the faction acts on a player's crime status, or {@code null}. */
  @Column(name = "polices_criminality")
  @Nullable
  private Boolean policesCriminality;

  /** Whether the faction's members have no legal rights, or {@code null}. */
  @Column(name = "no_legal_rights")
  @Nullable
  private Boolean noLegalRights;

  /**
   * The {@link FactionReputation} that rates a player's standing with the faction, or {@code null}
   * when the record names none or the catalogue does not list it.
   */
  @Column(name = "faction_reputation_id")
  @Nullable
  private UUID factionReputationId;

  /**
   * The allied {@link GameFaction} ids, in the catalogue's order; a faction the catalogue does not
   * list is left out.
   */
  @ElementCollection
  @CollectionTable(name = "game_faction_ally", joinColumns = @JoinColumn(name = "game_faction_id"))
  @OrderColumn(name = "position")
  @Column(name = "ally_id", nullable = false)
  private @NotNull List<UUID> allyIds = new ArrayList<>();

  /**
   * The enemy {@link GameFaction} ids, in the catalogue's order; a faction the catalogue does not
   * list is left out.
   */
  @ElementCollection
  @CollectionTable(name = "game_faction_enemy", joinColumns = @JoinColumn(name = "game_faction_id"))
  @OrderColumn(name = "position")
  @Column(name = "enemy_id", nullable = false)
  private @NotNull List<UUID> enemyIds = new ArrayList<>();

  /** The friendly-fire overrides, in the catalogue's order. */
  @ElementCollection
  @CollectionTable(
      name = "game_faction_friendly_fire",
      joinColumns = @JoinColumn(name = "game_faction_id"))
  @OrderColumn(name = "position")
  private @NotNull List<GameFactionFriendlyFire> friendlyFire = new ArrayList<>();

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

  @Override
  public void withdrawP4kOrigins() {
    P4kKeyedRow.super.withdrawP4kOrigins();
    friendlyFire =
        P4kEntryOrigins.withdrawn(
            friendlyFire,
            GameFactionFriendlyFire::p4kValueOrigin,
            GameFactionFriendlyFire::withP4kValueOrigin);
  }
}
