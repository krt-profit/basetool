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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UexKeyRef;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the external references of trade catalogue rows, without any game text. */
interface TradeReferenceRepository extends Repository<Terminal, UUID> {

  /**
   * Reads terminals with the station and city UEX puts them at.
   *
   * @param ids the terminals' ids
   * @return the known terminals
   */
  @Query(
      value =
          """
          SELECT t.id AS id, t.id_terminal AS uexId, t.name AS name,
                 COALESCE(NULLIF(t.space_station_name, ''), NULLIF(t.city_name, ''),
                          NULLIF(t.outpost_name, ''), t.name) AS placeName,
                 CASE WHEN COALESCE(t.space_station_name, '') = '' THEN
                   (SELECT MIN(c.id_city) FROM city c
                    WHERE c.name = t.city_name AND c.star_system_name = t.star_system_name)
                 END AS uexCityId,
                 (SELECT MIN(s.id_space_station) FROM space_station s
                  WHERE s.name = t.space_station_name
                    AND s.star_system_name = t.star_system_name) AS uexSpaceStationId
          FROM terminal t
          WHERE t.id IN (:ids)
          """,
      nativeQuery = true)
  List<TerminalRow> findTerminals(@Param("ids") Collection<UUID> ids);

  /**
   * Reads the places linked to starmap objects, the most telling one of each object first.
   *
   * @param objectIds the starmap objects' ids
   * @return the linked places
   */
  @Query(
      value =
          """
          SELECT p.object_id AS id, p.name AS placeName, p.city_id AS uexCityId,
                 p.station_id AS uexSpaceStationId
          FROM (
            SELECT starmap_object_id AS object_id, name, CAST(NULL AS INTEGER) AS city_id,
                   id_space_station AS station_id, 1 AS precedence, id
            FROM space_station WHERE starmap_object_id IN (:objectIds)
            UNION ALL
            SELECT starmap_object_id, name, id_city, NULL, 2, id
            FROM city WHERE starmap_object_id IN (:objectIds)
            UNION ALL
            SELECT starmap_object_id, name, NULL, NULL, 3, id
            FROM outpost WHERE starmap_object_id IN (:objectIds)
            UNION ALL
            SELECT starmap_object_id, name, NULL, NULL, 4, id
            FROM poi WHERE starmap_object_id IN (:objectIds)
            UNION ALL
            SELECT starmap_object_id, name, NULL, NULL, 5, id
            FROM terminal WHERE starmap_object_id IN (:objectIds)) p
          WHERE p.name IS NOT NULL
          ORDER BY p.precedence, p.id
          """,
      nativeQuery = true)
  List<PlaceRow> findPlacesAt(@Param("objectIds") Collection<UUID> objectIds);

  /**
   * Reads gateway orbits with the stations in them, the jump-point stations first.
   *
   * @param orbitIds the orbits' ids
   * @return one row per orbit and station, or one per orbit without a station
   */
  @Query(
      value =
          """
          SELECT o.id AS id, COALESCE(s.name, o.name) AS placeName,
                 CAST(NULL AS INTEGER) AS uexCityId, s.id_space_station AS uexSpaceStationId,
                 COALESCE(s.starmap_object_id, o.starmap_object_id) AS starmapObjectId
          FROM orbit o
          LEFT JOIN space_station s
            ON s.orbit_name = o.name AND s.star_system_name = o.star_system_name
          WHERE o.id IN (:orbitIds)
          ORDER BY s.is_jump_point DESC NULLS LAST, s.id_space_station, s.id
          """,
      nativeQuery = true)
  List<GatewayRow> findGateways(@Param("orbitIds") Collection<UUID> orbitIds);

  /**
   * Reads the GUIDs of starmap objects that are part of the game.
   *
   * @param objectIds the starmap objects' ids
   * @return the objects that are neither removed nor hidden
   */
  @Query(
      value =
          "SELECT id AS id, p4k_uuid AS guid FROM starmap_object"
              + " WHERE id IN (:objectIds) AND p4k_deleted_at IS NULL AND p4k_hidden_at IS NULL",
      nativeQuery = true)
  List<GuidRow> findGuids(@Param("objectIds") Collection<UUID> objectIds);

  /**
   * Reads items as quantum drives.
   *
   * @param ids the items' ids
   * @return the known items
   */
  @Query(
      value =
          "SELECT id AS id, uex_item_id AS uexId, name AS name, size_class AS size,"
              + " item_class AS itemClass, grade AS grade FROM game_item WHERE id IN (:ids)",
      nativeQuery = true)
  List<DriveRow> findDrives(@Param("ids") Collection<UUID> ids);

  /**
   * Reads star systems.
   *
   * @param ids their ids
   * @return the known rows
   */
  @Query(
      value =
          "SELECT id AS id, id_system AS uexId, name AS name,"
              + " CAST(NULL AS UUID) AS categoryId FROM star_system WHERE id IN (:ids)",
      nativeQuery = true)
  List<NameRow> findStarSystems(@Param("ids") Collection<UUID> ids);

  /**
   * Reads commodities.
   *
   * @param ids their ids
   * @return the known rows
   */
  @Query(
      value =
          "SELECT id AS id, id_commodity AS uexId, name AS name,"
              + " category_id AS categoryId FROM material WHERE id IN (:ids)",
      nativeQuery = true)
  List<NameRow> findCommodities(@Param("ids") Collection<UUID> ids);

  /**
   * Reads commodity categories.
   *
   * @param ids their ids
   * @return the known rows
   */
  @Query(
      value =
          "SELECT id AS id, CAST(NULL AS INTEGER) AS uexId, name AS name,"
              + " parent_id AS categoryId FROM material_category WHERE id IN (:ids)",
      nativeQuery = true)
  List<NameRow> findCategories(@Param("ids") Collection<UUID> ids);

  /**
   * Reads ship types.
   *
   * @param ids their ids
   * @return the known rows
   */
  @Query(
      value =
          "SELECT id AS id, uex_vehicle_id AS uexId, name AS name,"
              + " CAST(NULL AS UUID) AS categoryId FROM ship_type WHERE id IN (:ids)",
      nativeQuery = true)
  List<NameRow> findShipTypes(@Param("ids") Collection<UUID> ids);

  /**
   * Finds terminals by their UEX ids.
   *
   * @param uexIds the UEX ids
   * @return the known rows
   */
  @Query(
      value = "SELECT id AS id, id_terminal AS uexId FROM terminal WHERE id_terminal IN (:uexIds)",
      nativeQuery = true)
  List<UexKeyRef> findTerminalIds(@Param("uexIds") Collection<Integer> uexIds);

  /**
   * Finds star systems by their UEX ids.
   *
   * @param uexIds the UEX ids
   * @return the known rows
   */
  @Query(
      value = "SELECT id AS id, id_system AS uexId FROM star_system WHERE id_system IN (:uexIds)",
      nativeQuery = true)
  List<UexKeyRef> findStarSystemIds(@Param("uexIds") Collection<Integer> uexIds);

  /**
   * Finds commodities by their UEX ids.
   *
   * @param uexIds the UEX ids
   * @return the known rows
   */
  @Query(
      value =
          "SELECT id AS id, id_commodity AS uexId FROM material WHERE id_commodity IN (:uexIds)",
      nativeQuery = true)
  List<UexKeyRef> findCommodityIds(@Param("uexIds") Collection<Integer> uexIds);

  /**
   * Finds ship types by their UEX ids.
   *
   * @param uexIds the UEX ids
   * @return the known rows
   */
  @Query(
      value =
          "SELECT id AS id, uex_vehicle_id AS uexId FROM ship_type WHERE uex_vehicle_id IN"
              + " (:uexIds)",
      nativeQuery = true)
  List<UexKeyRef> findShipTypeIds(@Param("uexIds") Collection<Integer> uexIds);

  /**
   * Finds items by their UEX ids.
   *
   * @param uexIds the UEX ids
   * @return the known rows
   */
  @Query(
      value = "SELECT id AS id, uex_item_id AS uexId FROM game_item WHERE uex_item_id IN (:uexIds)",
      nativeQuery = true)
  List<UexKeyRef> findItemIds(@Param("uexIds") Collection<Integer> uexIds);

  /** A place as UEX names it. */
  interface PlaceRow {
    /**
     * Returns the id of the row the place was asked by.
     *
     * @return the terminal, starmap object or orbit id
     */
    UUID getId();

    /**
     * Returns the place's UEX name.
     *
     * @return the name
     */
    String getPlaceName();

    /**
     * Returns the UEX id of the city.
     *
     * @return the id, or {@code null} when the place is no city
     */
    @Nullable
    Integer getUexCityId();

    /**
     * Returns the UEX id of the space station.
     *
     * @return the id, or {@code null} when the place is no station
     */
    @Nullable
    Integer getUexSpaceStationId();
  }

  /** A terminal and its place. */
  interface TerminalRow extends PlaceRow {
    /**
     * Returns the terminal's UEX id.
     *
     * @return the id, or {@code null} when it has none
     */
    @Nullable
    Integer getUexId();

    /**
     * Returns the terminal's UEX name.
     *
     * @return the name
     */
    String getName();
  }

  /** A gateway orbit and a station in it. */
  interface GatewayRow extends PlaceRow {
    /**
     * Returns the starmap object the station or the orbit is linked to.
     *
     * @return the object's id, or {@code null} when neither is linked
     */
    @Nullable
    UUID getStarmapObjectId();
  }

  /** A starmap object's GUID. */
  interface GuidRow {
    /**
     * Returns the starmap object's id.
     *
     * @return the id
     */
    UUID getId();

    /**
     * Returns the object's GUID in the game files.
     *
     * @return the GUID
     */
    UUID getGuid();
  }

  /** The name of a catalogue row. */
  interface NameRow {
    /**
     * Returns the row's id.
     *
     * @return the id
     */
    UUID getId();

    /**
     * Returns the row's UEX id.
     *
     * @return the id, or {@code null} when it has none
     */
    @Nullable
    Integer getUexId();

    /**
     * Returns the row's name.
     *
     * @return the name
     */
    String getName();

    /**
     * Returns the category the row belongs to.
     *
     * @return the category's id, or {@code null}
     */
    @Nullable
    UUID getCategoryId();
  }

  /** An item as a quantum drive. */
  interface DriveRow {
    /**
     * Returns the item's id.
     *
     * @return the id
     */
    UUID getId();

    /**
     * Returns the item's UEX id.
     *
     * @return the id, or {@code null} when it has none
     */
    @Nullable
    Integer getUexId();

    /**
     * Returns the item's name.
     *
     * @return the name
     */
    String getName();

    /**
     * Returns the item's size.
     *
     * @return the size, or {@code null} when unknown
     */
    @Nullable
    Integer getSize();

    /**
     * Returns the name of the item's component class.
     *
     * @return the class, or {@code null} when unknown
     */
    @Nullable
    String getItemClass();

    /**
     * Returns the item's grade.
     *
     * @return the grade, or {@code null} when unknown
     */
    @Nullable
    String getGrade();
  }
}
