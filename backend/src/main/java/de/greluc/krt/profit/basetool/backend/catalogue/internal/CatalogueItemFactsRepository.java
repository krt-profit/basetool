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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** The bulk reads behind the catalogue exchange's items domain (REQ-CATX-013). */
interface CatalogueItemFactsRepository extends Repository<GameItem, UUID> {

  /**
   * Reads every game item with its manufacturer in one query.
   *
   * @return every item, in no particular order
   */
  @NotNull
  @Query("SELECT gi FROM GameItem gi LEFT JOIN FETCH gi.manufacturer")
  List<GameItem> findAllWithManufacturer();

  /**
   * Reads every stored stat base value without loading an entity.
   *
   * @return every stat row, in no particular order
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.StoredItemStat("
          + "s.gameItem.id, s.property, s.baseValue, s.source, s.p4kValueOrigin)"
          + " FROM GameItemStat s")
  List<StoredItemStat> findAllStats();

  /**
   * Reads every stored item fact without loading an entity (REQ-P4K-111).
   *
   * @return every fact row, in no particular order
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.StoredItemFact("
          + "f.gameItem.id, f.fact, f.factValue, f.p4kValueOrigin)"
          + " FROM GameItemFactValue f")
  List<StoredItemFact> findAllFacts();
}
