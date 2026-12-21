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

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Reads the faction reputations, reputation contexts, scopes, standings, perk lists and game
 * factions for the catalogue exchange's snapshot; the id lists load in batches ({@code
 * default_batch_fetch_size}).
 */
interface CatalogueFactionFactsRepository extends Repository<FactionReputation, UUID> {

  /**
   * Reads every faction reputation.
   *
   * @return the factions
   */
  @NotNull
  @Query("SELECT f FROM FactionReputation f")
  List<FactionReputation> findAllFactions();

  /**
   * Reads every reputation context with its scope ids.
   *
   * @return the contexts
   */
  @NotNull
  @Query("SELECT DISTINCT c FROM ReputationContext c LEFT JOIN FETCH c.scopeIds")
  List<ReputationContext> findAllContexts();

  /**
   * Reads every reputation scope with its ladder.
   *
   * @return the scopes
   */
  @NotNull
  @Query("SELECT DISTINCT s FROM ReputationScope s LEFT JOIN FETCH s.standingIds")
  List<ReputationScope> findAllScopes();

  /**
   * Reads every reputation standing.
   *
   * @return the standings
   */
  @NotNull
  @Query("SELECT s FROM ReputationStanding s")
  List<ReputationStanding> findAllStandings();

  /**
   * Reads every perk list with its perks.
   *
   * @return the perk lists
   */
  @NotNull
  @Query("SELECT DISTINCT l FROM ReputationPerkList l LEFT JOIN FETCH l.perks")
  List<ReputationPerkList> findAllPerkLists();

  /**
   * Reads every game faction; its id lists and friendly-fire overrides load in batches.
   *
   * @return the game factions
   */
  @NotNull
  @Query("SELECT g FROM GameFaction g")
  List<GameFaction> findAllGameFactions();

  /**
   * Reads the P4K GUIDs of the given game items, the rewards of perks.
   *
   * @param ids the items' ids
   * @return the GUID and id pairs of the items that carry a P4K GUID
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueGuidId("
          + "i.p4kUuid, i.id) FROM GameItem i WHERE i.id IN :ids AND i.p4kUuid IS NOT NULL")
  List<CatalogueGuidId> findItemGuids(@NotNull @Param("ids") Collection<UUID> ids);
}
