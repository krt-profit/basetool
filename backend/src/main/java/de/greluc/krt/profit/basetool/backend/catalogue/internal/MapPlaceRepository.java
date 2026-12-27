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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads what the starmap shows of the UEX places, terminals, shops and storage places. */
interface MapPlaceRepository extends Repository<StarmapObject, UUID> {

  /** The columns every linked UEX table shares, for a row aliased {@code x}. */
  String NAMES =
      """
      SELECT x.starmap_object_id AS objectId, x.name AS name, x.code AS code,
      x.star_system_name AS starSystemName, x.is_available_live IS NOT FALSE AS live,
      """;

  /** The columns of a place's equipment besides its refinery, for a row aliased {@code x}. */
  String FACILITIES =
      """
      , COALESCE(x.has_clinic, FALSE) AS clinic,
      COALESCE(x.has_refuel, FALSE) AS refuel, COALESCE(x.has_repair, FALSE) AS repair,
      COALESCE(x.has_freight_elevator, FALSE) AS freightElevator,
      COALESCE(x.has_loading_dock, FALSE) AS loadingDock,
      x.has_loading_dock_overridden AS loadingDockOverridden
      """;

  /** The columns of a body in place of {@link #FACILITIES}. */
  String NO_FACILITIES =
      """
      , FALSE AS clinic, FALSE AS refuel, FALSE AS repair,
      FALSE AS freightElevator, FALSE AS loadingDock, FALSE AS loadingDockOverridden
      """;

  /** What {@link #NAMES} is followed by for a table that holds no stations. */
  String NO_STATION = " FALSE AS station, FALSE AS gateway,";

  /** The nickname column of a table that has one. */
  String NICKNAME = " x.nickname AS nickname,";

  /** The nickname column of a table without one. */
  String NO_NICKNAME = " CAST(NULL AS TEXT) AS nickname,";

  /** Leaves out the rows without a link. */
  String LINKED = " WHERE x.starmap_object_id IS NOT NULL AND x.name IS NOT NULL ";

  /**
   * Selects the planets, moons, cities, space stations, outposts and points of interest that are
   * linked to a starmap object. Orbits and star systems share the names of the bodies they stand
   * for and are left out.
   */
  String LINKED_PLACES =
      NAMES
          + NO_NICKNAME
          + NO_STATION
          + " FALSE AS refinery"
          + NO_FACILITIES
          + " FROM planet x"
          + LINKED
          + " UNION ALL "
          + NAMES
          + NO_NICKNAME
          + NO_STATION
          + " FALSE AS refinery"
          + NO_FACILITIES
          + " FROM moon x"
          + LINKED
          + " UNION ALL "
          + NAMES
          + NO_NICKNAME
          + NO_STATION
          + " x.has_refinery_terminal AS refinery"
          + FACILITIES
          + " FROM city x"
          + LINKED
          + " UNION ALL "
          + NAMES
          + NICKNAME
          + " TRUE AS station, COALESCE(x.is_jump_point, FALSE) AS gateway,"
          + " x.has_refinery_terminal AS refinery"
          + FACILITIES
          + " FROM space_station x"
          + LINKED
          + " UNION ALL "
          + NAMES
          + NICKNAME
          + NO_STATION
          + " FALSE AS refinery"
          + FACILITIES
          + " FROM outpost x"
          + LINKED
          + " UNION ALL "
          + NAMES
          + NICKNAME
          + NO_STATION
          + " FALSE AS refinery"
          + FACILITIES
          + " FROM poi x"
          + LINKED;

  /** The order of {@link #LINKED_PLACES}. */
  String BY_OBJECT = " ORDER BY objectId, name, code";

  /**
   * Reads the linked UEX places.
   *
   * @return the linked rows, ordered by object and name
   */
  @Query(value = LINKED_PLACES + BY_OBJECT, nativeQuery = true)
  List<LinkedPlaceRow> findLinkedPlaces();

  /**
   * Reads the UEX places linked to some objects.
   *
   * @param objectIds the starmap objects; never empty
   * @return the linked rows, ordered by object and name
   */
  @Query(
      value =
          "SELECT * FROM (" + LINKED_PLACES + ") p WHERE p.objectId IN (:objectIds)" + BY_OBJECT,
      nativeQuery = true)
  List<LinkedPlaceRow> findLinkedPlacesOf(@Param("objectIds") Collection<UUID> objectIds);

  /**
   * Reads what UEX states about the live places linked to one object.
   *
   * @param objectId the starmap object
   * @return one row per linked place, by name
   */
  @Query(
      value =
          """
          SELECT s.faction AS faction, s.jurisdiction AS jurisdiction, s.armistice AS armistice,
          s.monitored AS monitored FROM (
            SELECT name, faction_name AS faction, jurisdiction_name AS jurisdiction,
              CAST(NULL AS BOOLEAN) AS armistice, CAST(NULL AS BOOLEAN) AS monitored
            FROM planet WHERE starmap_object_id = :objectId AND is_available_live IS NOT FALSE
            UNION ALL
            SELECT name, faction_name, jurisdiction_name, NULL, NULL
            FROM moon WHERE starmap_object_id = :objectId AND is_available_live IS NOT FALSE
            UNION ALL
            SELECT name, faction_name, jurisdiction_name, is_armistice, is_monitored
            FROM city WHERE starmap_object_id = :objectId AND is_available_live IS NOT FALSE
            UNION ALL
            SELECT name, faction_name, jurisdiction_name, is_armistice, is_monitored
            FROM space_station WHERE starmap_object_id = :objectId AND is_available_live IS NOT FALSE
            UNION ALL
            SELECT name, faction_name, jurisdiction_name, is_armistice, is_monitored
            FROM outpost WHERE starmap_object_id = :objectId AND is_available_live IS NOT FALSE
            UNION ALL
            SELECT name, faction_name, jurisdiction_name, is_armistice, is_monitored
            FROM poi WHERE starmap_object_id = :objectId AND is_available_live IS NOT FALSE) s
          ORDER BY s.name
          """,
      nativeQuery = true)
  List<PlaceStatementRow> findStatements(@Param("objectId") UUID objectId);

  /** Selects the terminals that are live and that no admin hid. */
  String SHOWN_TERMINALS =
      """
      SELECT t.id AS id, t.name AS name, t.code AS code, t.type AS type FROM Terminal t
      WHERE t.hidden = FALSE AND t.name IS NOT NULL
        AND (t.isAvailableLive IS NULL OR t.isAvailableLive = TRUE)
      """;

  /** The order of {@link #SHOWN_TERMINALS}. */
  String BY_TERMINAL_NAME = " ORDER BY t.name, t.id";

  /**
   * Reads the terminals the starmap shows.
   *
   * @return the terminals by name
   */
  @Query(SHOWN_TERMINALS + BY_TERMINAL_NAME)
  List<TerminalRow> findShownTerminals();

  /**
   * Reads those of some terminals that the starmap shows.
   *
   * @param ids the terminals
   * @return the shown ones by name
   */
  @Query(SHOWN_TERMINALS + " AND t.id IN :ids" + BY_TERMINAL_NAME)
  List<TerminalRow> findShownTerminalsAmong(@Param("ids") Collection<UUID> ids);

  /** Selects the shops the last import has. */
  String SHOWN_SHOPS =
      """
      SELECT s.id AS id, COALESCE(s.registryName, s.entityName, s.shopKey) AS gameName,
      t.name AS terminalName, o.name AS placeName,
      s.kind AS kind, s.starmapObjectId AS objectId, s.terminalId AS terminalId FROM Shop s
      LEFT JOIN Terminal t ON t.id = s.terminalId
      LEFT JOIN StarmapObject o ON o.id = s.starmapObjectId
      WHERE s.p4kDeletedAt IS NULL AND s.p4kHiddenAt IS NULL
      """;

  /** The order of {@link #SHOWN_SHOPS}. */
  String BY_SHOP_NAME = " ORDER BY COALESCE(s.registryName, s.entityName, s.shopKey), s.id";

  /**
   * Reads the shops the starmap shows.
   *
   * @return the shops by name
   */
  @Query(SHOWN_SHOPS + BY_SHOP_NAME)
  List<ShopRow> findShownShops();

  /**
   * Reads the shown shops the import puts at an object or that are linked to one of some terminals.
   *
   * @param objectId the starmap object
   * @param terminalIds the terminals
   * @return the shops by name
   */
  @Query(
      SHOWN_SHOPS
          + " AND (s.starmapObjectId = :objectId OR s.terminalId IN :terminalIds)"
          + BY_SHOP_NAME)
  List<ShopRow> findShownShopsOf(
      @Param("objectId") UUID objectId, @Param("terminalIds") Collection<UUID> terminalIds);

  /**
   * Reads those of some shops that the starmap shows.
   *
   * @param ids the shops; never empty
   * @return the shown ones by name
   */
  @Query(SHOWN_SHOPS + " AND s.id IN :ids" + BY_SHOP_NAME)
  List<ShopRow> findShownShopsAmong(@Param("ids") Collection<UUID> ids);

  /**
   * Reads the names of the storage places, whose ids are those of their starmap objects.
   *
   * @return the storage places, those taken out of the pickers included
   */
  @Query("SELECT l.id AS id, l.name AS name FROM Location l")
  List<StorageRow> findStoragePlaces();

  /**
   * Finds the storage places among some objects.
   *
   * @param objectIds the starmap objects
   * @return the ids of those that are a storage place
   */
  @Query("SELECT l.id FROM Location l WHERE l.id IN :objectIds")
  Set<UUID> findStoragePlacesAmong(@Param("objectIds") Collection<UUID> objectIds);

  /**
   * Reads the name of an object's storage place.
   *
   * @param objectId the starmap object
   * @return the storage place, one taken out of the pickers included
   */
  @Query("SELECT l.id AS id, l.name AS name FROM Location l WHERE l.id = :objectId")
  Optional<StorageRow> findStoragePlace(@Param("objectId") UUID objectId);

  /** A UEX place that is linked to a starmap object. */
  interface LinkedPlaceRow {

    /**
     * Returns the object the place is linked to.
     *
     * @return the starmap object's id
     */
    UUID getObjectId();

    /**
     * Returns the place's name.
     *
     * @return the UEX name
     */
    String getName();

    /**
     * Returns the place's short code.
     *
     * @return the UEX code, or {@code null}
     */
    @Nullable
    String getCode();

    /**
     * Returns the place's nickname.
     *
     * @return the UEX nickname, or {@code null}
     */
    @Nullable
    String getNickname();

    /**
     * Returns the name of the star system UEX puts the place in.
     *
     * @return the system's name, or {@code null}
     */
    @Nullable
    String getStarSystemName();

    /**
     * Whether the place is available in the live game.
     *
     * @return {@code false} only when UEX says it is not
     */
    boolean getLive();

    /**
     * Whether the place is a space station.
     *
     * @return {@code true} for a station and a gateway
     */
    boolean getStation();

    /**
     * Whether the place is a gateway.
     *
     * @return {@code true} for a station UEX marks as a jump point
     */
    boolean getGateway();

    /**
     * Whether the place takes refinery orders.
     *
     * @return {@code true} with a live refinery terminal (REQ-REFINERY-020)
     */
    boolean getRefinery();

    /**
     * Whether the place has a clinic.
     *
     * @return UEX's statement, {@code false} without one
     */
    boolean getClinic();

    /**
     * Whether ships refuel at the place.
     *
     * @return UEX's statement, {@code false} without one
     */
    boolean getRefuel();

    /**
     * Whether ships are repaired at the place.
     *
     * @return UEX's statement, {@code false} without one
     */
    boolean getRepair();

    /**
     * Whether the place has a freight elevator.
     *
     * @return UEX's statement, {@code false} without one
     */
    boolean getFreightElevator();

    /**
     * Whether the place has a loading dock.
     *
     * @return an admin's or UEX's statement, {@code false} without one
     */
    boolean getLoadingDock();

    /**
     * Whether an admin decided about the loading dock.
     *
     * @return {@code true} when {@link #getLoadingDock()} is the admin's word
     */
    boolean getLoadingDockOverridden();
  }

  /** What UEX states about a linked place. */
  interface PlaceStatementRow {

    /**
     * Returns the faction.
     *
     * @return its UEX name, or {@code null}
     */
    @Nullable
    String getFaction();

    /**
     * Returns the jurisdiction.
     *
     * @return its UEX name, or {@code null}
     */
    @Nullable
    String getJurisdiction();

    /**
     * Whether an armistice holds at the place.
     *
     * @return UEX's statement, or {@code null}
     */
    @Nullable
    Boolean getArmistice();

    /**
     * Whether the place is monitored.
     *
     * @return UEX's statement, or {@code null}
     */
    @Nullable
    Boolean getMonitored();
  }

  /** A terminal the starmap shows. */
  interface TerminalRow {

    /**
     * Returns the terminal.
     *
     * @return its id
     */
    UUID getId();

    /**
     * Returns the terminal's name.
     *
     * @return the UEX name
     */
    String getName();

    /**
     * Returns the terminal's short code.
     *
     * @return the UEX code, or {@code null}
     */
    @Nullable
    String getCode();

    /**
     * Returns the terminal's type.
     *
     * @return the UEX type, or {@code null}
     */
    @Nullable
    String getType();
  }

  /** A shop the starmap shows. */
  interface ShopRow {

    /**
     * Returns the shop.
     *
     * @return its id
     */
    UUID getId();

    /**
     * Returns the shop's name in the game.
     *
     * @return the registry's name, else that of its entity, else its key
     */
    String getGameName();

    /**
     * Returns the name of the UEX terminal the shop is linked to.
     *
     * @return the name, or {@code null} while unlinked
     */
    @Nullable
    String getTerminalName();

    /**
     * Returns the English name of the object the import puts the shop at.
     *
     * @return the name, or {@code null}
     */
    @Nullable
    String getPlaceName();

    /**
     * Returns the shop's kind.
     *
     * @return the kind, or {@code null}
     */
    @Nullable
    P4kShopKind getKind();

    /**
     * Returns the object the import puts the shop at.
     *
     * @return the starmap object's id, or {@code null}
     */
    @Nullable
    UUID getObjectId();

    /**
     * Returns the UEX terminal the shop is linked to.
     *
     * @return the terminal's id, or {@code null}
     */
    @Nullable
    UUID getTerminalId();
  }

  /** The name of a storage place. */
  interface StorageRow {

    /**
     * Returns the storage place.
     *
     * @return its id, which is that of its starmap object
     */
    UUID getId();

    /**
     * Returns the storage place's curated name.
     *
     * @return the name
     */
    String getName();
  }
}
