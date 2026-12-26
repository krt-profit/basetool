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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for {@link GameItemFactValue}, the stored item facts (REQ-P4K-111). */
@Repository
public interface GameItemFactValueRepository extends JpaRepository<GameItemFactValue, UUID> {

  /**
   * Returns every stored fact of several game items in one query.
   *
   * @param gameItemIds the game items' ids
   * @return the items' fact rows, empty when none is stored
   */
  List<GameItemFactValue> findByGameItemIdIn(Collection<UUID> gameItemIds);

  /**
   * Counts the stored values of some facts, those of an item the P4K sweep stamped left out.
   *
   * @param facts the facts
   * @return the number of {@code game_item_fact} rows
   */
  @Query(
      "SELECT COUNT(f) FROM GameItemFactValue f"
          + " WHERE f.fact IN :facts AND f.gameItem.p4kDeletedAt IS NULL")
  long countLiveByFactIn(@Param("facts") Collection<GameItemFact> facts);

  /**
   * Counts the game items that carry at least one stored fact.
   *
   * @return the number of distinct items with a {@code game_item_fact} row
   */
  @Query("SELECT COUNT(DISTINCT f.gameItem) FROM GameItemFactValue f")
  long countItemsWithFacts();
}
