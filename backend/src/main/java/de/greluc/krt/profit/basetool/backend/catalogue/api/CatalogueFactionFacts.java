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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of one P4K faction reputation the catalogue exchange delivers (REQ-CATX-023), with the
 * scopes of its context and their standing ladders, its perk lists and the game factions it rates;
 * each value carries the origin the P4K import attested for it (REQ-P4K-114). Game texts are not
 * part of it.
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID
 * @param className the record name
 * @param recordName the record's own name
 * @param lawful whether the faction is lawful
 * @param npc whether the faction is one of non-player characters
 * @param contextGuid the GUID of the faction's reputation context
 * @param hostility the standing from which the faction turns hostile
 * @param allied the standing from which the faction counts a player as allied
 * @param allies the allied faction reputations, in the catalogue's order
 * @param enemies the enemy faction reputations, in the catalogue's order
 * @param earnedScopeGuids the scopes released contracts grant the faction's reputation in
 * @param scopes the scopes of the faction's context in the context's order, without those a review
 *     hid; attested when both the faction's context and the context's scope list are
 * @param perkLists the perk lists the faction rewards from, in the catalogue's order
 * @param gameFactions the game factions this faction reputation rates, ordered by GUID
 * @param p4kDeletedAt when the P4K import last missed the faction, or {@code null}
 * @param p4kHiddenAt when a review hid the faction, or {@code null}
 */
public record CatalogueFactionFacts(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull CatalogueAttested<String> className,
    @NotNull CatalogueAttested<String> recordName,
    @NotNull CatalogueAttested<Boolean> lawful,
    @NotNull CatalogueAttested<Boolean> npc,
    @NotNull CatalogueAttested<UUID> contextGuid,
    @NotNull CatalogueAttested<StandingRule> hostility,
    @NotNull CatalogueAttested<StandingRule> allied,
    @NotNull CatalogueAttested<List<FactionLink>> allies,
    @NotNull CatalogueAttested<List<FactionLink>> enemies,
    @NotNull CatalogueAttested<List<UUID>> earnedScopeGuids,
    @NotNull CatalogueAttested<List<Scope>> scopes,
    @NotNull CatalogueAttested<List<PerkList>> perkLists,
    @NotNull @Unmodifiable List<GameFaction> gameFactions,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt) {

  /** Copies the game factions. */
  public CatalogueFactionFacts {
    gameFactions = List.copyOf(gameFactions);
  }

  /**
   * A threshold of the faction: a standing of a scope.
   *
   * @param sourceType the game's source of the reputation the rule reads, or {@code null}
   * @param scopeGuid the scope's GUID, or {@code null} when the Basetool holds no such scope
   * @param standingGuid the standing's GUID, or {@code null} when the Basetool holds no such
   *     standing
   */
  public record StandingRule(
      @Nullable String sourceType, @Nullable UUID scopeGuid, @Nullable UUID standingGuid) {}

  /**
   * Another faction reputation the Basetool holds.
   *
   * @param id its Basetool id
   * @param guid its P4K GUID
   */
  public record FactionLink(@NotNull UUID id, @NotNull UUID guid) {}

  /**
   * A reputation scope of the faction's context with its ladder.
   *
   * @param guid the scope's GUID
   * @param className the record name
   * @param scopeName the scope's own key
   * @param initialReputation the reputation a player starts with
   * @param reputationCeiling the highest reputation the scope holds
   * @param primary whether the context shows this scope first, attested with the context's primary
   *     scope
   * @param standings the ladder, lowest standing first, without those a review hid
   * @param p4kDeletedAt when the P4K import last missed the scope, or {@code null}
   */
  public record Scope(
      @NotNull UUID guid,
      @NotNull CatalogueAttested<String> className,
      @NotNull CatalogueAttested<String> scopeName,
      @NotNull CatalogueAttested<Long> initialReputation,
      @NotNull CatalogueAttested<Long> reputationCeiling,
      @NotNull CatalogueAttested<Boolean> primary,
      @NotNull CatalogueAttested<List<Standing>> standings,
      @Nullable Instant p4kDeletedAt) {}

  /**
   * One rung of a scope's ladder.
   *
   * @param guid the standing's GUID
   * @param className the record name
   * @param recordName the record's own name
   * @param minReputation the reputation at which the standing begins
   * @param gated whether a gate mission is needed to pass beyond it
   * @param driftReputation the reputation it drifts by per drift period
   * @param driftTimeHours the drift period in hours
   * @param p4kDeletedAt when the P4K import last missed the standing, or {@code null}
   */
  public record Standing(
      @NotNull UUID guid,
      @NotNull CatalogueAttested<String> className,
      @NotNull CatalogueAttested<String> recordName,
      @NotNull CatalogueAttested<Long> minReputation,
      @NotNull CatalogueAttested<Boolean> gated,
      @NotNull CatalogueAttested<Long> driftReputation,
      @NotNull CatalogueAttested<Double> driftTimeHours,
      @Nullable Instant p4kDeletedAt) {}

  /**
   * A perk list the faction rewards from.
   *
   * @param guid the list's GUID
   * @param className the record name
   * @param perks the perks, in the list's order
   * @param p4kDeletedAt when the P4K import last missed the list, or {@code null}
   */
  public record PerkList(
      @NotNull UUID guid,
      @NotNull CatalogueAttested<String> className,
      @NotNull @Unmodifiable List<Perk> perks,
      @Nullable Instant p4kDeletedAt) {

    /** Copies the perks. */
    public PerkList {
      perks = List.copyOf(perks);
    }
  }

  /**
   * One perk: the reward a player earns at a standing of a scope.
   *
   * @param scopeGuid the scope's GUID, or {@code null} when the Basetool holds no such scope
   * @param standingGuid the standing's GUID, or {@code null} when the Basetool holds no such
   *     standing
   * @param perkType the perk's type as the game names it, or {@code null}
   * @param perkName the perk's own name in the game data, or {@code null}
   * @param rewardItemId the Basetool id of the item it rewards, or {@code null}
   * @param rewardItemGuid the P4K GUID of the item it rewards, or {@code null}
   * @param origin the strictest origin of the perk's values
   */
  public record Perk(
      @Nullable UUID scopeGuid,
      @Nullable UUID standingGuid,
      @Nullable String perkType,
      @Nullable String perkName,
      @Nullable UUID rewardItemId,
      @Nullable UUID rewardItemGuid,
      @NotNull P4kValueOrigin origin) {}

  /**
   * A game faction this faction reputation rates.
   *
   * @param guid the game faction's GUID
   * @param className the record name
   * @param factionType the faction type as the game names it
   * @param defaultReaction the reaction to a stranger as the game names it
   * @param ableToArrest whether the faction may arrest a player
   * @param policesLawfulTrespass whether it acts on trespass in lawful space
   * @param policesCriminality whether it acts on a player's crime status
   * @param noLegalRights whether its members have no legal rights
   * @param allyGuids the allied game factions' GUIDs, in the catalogue's order
   * @param enemyGuids the enemy game factions' GUIDs, in the catalogue's order
   * @param friendlyFire the friendly-fire overrides, in the catalogue's order
   * @param linkOrigin the origin of the game faction's link to this faction reputation
   * @param p4kDeletedAt when the P4K import last missed the game faction, or {@code null}
   */
  public record GameFaction(
      @NotNull UUID guid,
      @NotNull CatalogueAttested<String> className,
      @NotNull CatalogueAttested<String> factionType,
      @NotNull CatalogueAttested<String> defaultReaction,
      @NotNull CatalogueAttested<Boolean> ableToArrest,
      @NotNull CatalogueAttested<Boolean> policesLawfulTrespass,
      @NotNull CatalogueAttested<Boolean> policesCriminality,
      @NotNull CatalogueAttested<Boolean> noLegalRights,
      @NotNull CatalogueAttested<List<UUID>> allyGuids,
      @NotNull CatalogueAttested<List<UUID>> enemyGuids,
      @NotNull @Unmodifiable List<FriendlyFire> friendlyFire,
      @NotNull P4kValueOrigin linkOrigin,
      @Nullable Instant p4kDeletedAt) {

    /** Copies the overrides. */
    public GameFaction {
      friendlyFire = List.copyOf(friendlyFire);
    }
  }

  /**
   * A friendly-fire override of a game faction.
   *
   * @param reaction the reaction it applies to as the game names it, or {@code null}
   * @param allowFriendlyFire whether the faction tolerates the fire, or {@code null}
   * @param origin the strictest origin of the override's values
   */
  public record FriendlyFire(
      @Nullable String reaction,
      @Nullable Boolean allowFriendlyFire,
      @NotNull P4kValueOrigin origin) {}
}
