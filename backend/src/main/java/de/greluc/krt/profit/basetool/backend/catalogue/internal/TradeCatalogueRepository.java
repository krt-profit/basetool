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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PriceRowAges;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableMaterialJpql;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Reads what trade routes need of terminals, their places and commodities, a query per table. */
interface TradeCatalogueRepository extends Repository<Terminal, UUID> {

  /**
   * Reads the commodity terminals of the live game that UEX shows and no admin hid.
   *
   * @return the terminals
   */
  @Query(
      value =
          """
          SELECT t.id AS "id",
                 s.id AS "starSystemId",
                 t.star_system_name AS "starSystemName",
                 t.space_station_name AS "spaceStationName",
                 t.city_name AS "cityName",
                 t.outpost_name AS "outpostName",
                 t.is_auto_load AS "autoLoad",
                 t.has_loading_dock AS "loadingDock",
                 t.has_freight_elevator AS "freightElevator",
                 t.max_container_size AS "maxContainerSize",
                 t.is_refuel AS "refuelling"
          FROM terminal t
          LEFT JOIN star_system s
            ON s.name = t.star_system_name AND s.is_available_live = TRUE
          WHERE t.type = 'commodity'
            AND t.is_available_live = TRUE
            AND t.is_visible IS NOT FALSE
            AND t.hidden IS NOT TRUE
          """,
      nativeQuery = true)
  List<TradeTerminalRow> findTerminals();

  /**
   * Reads every space station, city, outpost and point of interest.
   *
   * @return the places
   */
  @Query(
      value =
          """
          SELECT 'SPACE_STATION' AS "kind", starmap_object_id AS "starmapObjectId",
                 star_system_name AS "starSystemName", name AS "name",
                 is_armistice AS "armistice", is_monitored AS "monitored",
                 has_refuel AS "refuelling"
          FROM space_station
          UNION ALL
          SELECT 'CITY', starmap_object_id, star_system_name, name, is_armistice, is_monitored,
                 has_refuel
          FROM city
          UNION ALL
          SELECT 'OUTPOST', starmap_object_id, star_system_name, name, is_armistice, is_monitored,
                 has_refuel
          FROM outpost
          UNION ALL
          SELECT 'POI', starmap_object_id, star_system_name, name, is_armistice, is_monitored,
                 has_refuel
          FROM poi
          """,
      nativeQuery = true)
  List<TradePlaceRow> findPlaces();

  /**
   * Reads the starmap tree.
   *
   * @return every object that has a parent, with that parent
   */
  @Query(
      "SELECT o.id AS id, o.parentId AS parentId FROM StarmapObject o WHERE o.parentId IS NOT NULL")
  List<StarmapParentRow> findStarmapParents();

  /**
   * Reads the commodities the pickers offer.
   *
   * @return the commodities
   */
  @Query("SELECT m FROM Material m WHERE" + SelectableMaterialJpql.SELECTABLE_MATERIAL)
  List<Material> findCommodities();

  /**
   * Reads every price row with a price on one of its sides.
   *
   * @return the rows, by terminal and then by commodity
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts(
          p.terminal.id, p.material.id,
          p.priceBuy, p.priceBuyAvg, p.scuBuy, p.inventoryGradeBuy,
          p.priceSell, p.priceSellAvg, p.scuSell, p.scuSellStock, p.inventoryGradeSell,
          p.dateModified, p.containerSizes)
      FROM MaterialPrice p
      WHERE p.priceBuy IS NOT NULL OR p.priceSell IS NOT NULL
      ORDER BY p.terminal.id, p.material.id
      """)
  List<TradeOfferFacts> findOffers();

  /**
   * Counts the price rows with a price on one of their sides by their report time.
   *
   * @param freshSince from when on a row is fresh
   * @param staleSince from when on an older row is stale
   * @return the counts
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.PriceRowAges(
          COUNT(CASE WHEN p.dateModified >= :freshSince THEN 1 END),
          COUNT(CASE WHEN p.dateModified < :freshSince AND p.dateModified >= :staleSince
                THEN 1 END),
          COUNT(CASE WHEN p.dateModified IS NULL OR p.dateModified < :staleSince THEN 1 END))
      FROM MaterialPrice p
      WHERE p.priceBuy IS NOT NULL OR p.priceSell IS NOT NULL
      """)
  PriceRowAges countOffersByAge(Instant freshSince, Instant staleSince);

  /**
   * Finds the terminals among some ids, whatever their state.
   *
   * @param ids the ids
   * @return those of a terminal
   */
  @Query("SELECT t.id FROM Terminal t WHERE t.id IN :ids")
  List<UUID> findTerminalIdsIn(Collection<UUID> ids);

  /**
   * Finds the commodities among some ids, whatever their state.
   *
   * @param ids the ids
   * @return those of a commodity
   */
  @Query("SELECT m.id FROM Material m WHERE m.id IN :ids")
  List<UUID> findCommodityIdsIn(Collection<UUID> ids);
}
