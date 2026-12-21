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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Reads the shops, their starmap links and their item lists for the catalogue exchange. */
interface CatalogueShopFactsRepository extends Repository<Shop, UUID> {

  /**
   * Reads every shop.
   *
   * @return the shops
   */
  @NotNull
  @Query("SELECT s FROM Shop s")
  List<Shop> findAllShops();

  /**
   * Reads the P4K GUID of every starmap object a shop links to.
   *
   * @return the objects' GUIDs
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.StoredGuid("
          + "o.id, o.p4kUuid)"
          + " FROM StarmapObject o WHERE o.id IN (SELECT s.starmapObjectId FROM Shop s)")
  List<StoredGuid> findShopStarmapGuids();

  /**
   * Reads every shop's item link with its item's P4K GUID.
   *
   * @return the item links
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.StoredShopItem("
          + "i.shopId, i.gameItemId, g.p4kUuid)"
          + " FROM ShopItem i, GameItem g WHERE g.id = i.gameItemId")
  List<StoredShopItem> findAllItems();
}
