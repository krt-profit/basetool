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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the loadouts of hangar ships (REQ-LOADOUT-001). */
@Repository
public interface LoadoutRepository extends JpaRepository<Loadout, UUID> {

  /** One mark per ship aliased {@code s} that has a loadout. */
  String MARKS =
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.ShipLoadoutMark(
        s.id, COUNT(l), a.loadoutId, MAX(CASE WHEN l.id = a.loadoutId THEN l.name END))
      FROM Ship s JOIN Loadout l ON l.shipId = s.id LEFT JOIN ActiveLoadout a ON a.id = s.id
      WHERE s.id IN :shipIds
      """;

  /** Groups {@link #MARKS} by ship. */
  String BY_SHIP = " GROUP BY s.id, a.loadoutId ORDER BY s.id";

  /**
   * Reads the marks of some ships.
   *
   * @param shipIds the ships
   * @return the marks of those that have a loadout
   */
  @Query(MARKS + BY_SHIP)
  List<ShipLoadoutMark> findMarksOf(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Reads the marks of some ships of a member.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param shipIds the ships
   * @return the marks of those the member holds that have a loadout
   */
  @Query(MARKS + " AND s.owner.id = :ownerId" + BY_SHIP)
  List<ShipLoadoutMark> findMarksHeldBy(
      @Param("ownerId") UUID ownerId, @Param("shipIds") Collection<UUID> shipIds);

  /**
   * Reads the loadouts of the requested ships a member owns.
   *
   * @param shipIds the ships
   * @param ownerId the member's {@code app_user.id}
   * @return the loadouts, the oldest first
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout(l.id, s.id, l.name)
      FROM Loadout l JOIN Ship s ON s.id = l.shipId
      WHERE s.id IN :shipIds AND s.owner.id = :ownerId ORDER BY l.createdAt, l.id
      """)
  List<StoredLoadout> findStoredOf(
      @Param("shipIds") Collection<UUID> shipIds, @Param("ownerId") UUID ownerId);

  /** One row per loadout aliased {@code l} with its ship. */
  String WITH_SHIP =
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutOfShip(
        l.id, s.id, s.shipType.name)
      FROM Loadout l JOIN Ship s ON s.id = l.shipId
      """;

  /**
   * Lists the loadouts of some ships.
   *
   * @param shipIds the ships
   * @return their loadouts
   */
  @Query(WITH_SHIP + " WHERE s.id IN :shipIds")
  List<LoadoutOfShip> findLoadoutsOfShips(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Reads some loadouts with their ships.
   *
   * @param loadoutIds the loadouts
   * @return those that exist
   */
  @Query(WITH_SHIP + " WHERE l.id IN :loadoutIds")
  List<LoadoutOfShip> findLoadoutsWithShip(@Param("loadoutIds") Collection<UUID> loadoutIds);

  /**
   * Lists who holds some ships.
   *
   * @param shipIds the ships
   * @return each owner once
   */
  @Query("SELECT DISTINCT s.owner.id FROM Ship s WHERE s.id IN :shipIds")
  List<UUID> findOwnersOf(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Reads who holds the ship of a loadout, by the state of the database at the call.
   *
   * @param loadoutId the loadout
   * @return the owner, or nothing when the loadout is gone
   */
  @Query(
      "SELECT s.owner.id FROM Ship s"
          + " WHERE s.id = (SELECT l.shipId FROM Loadout l WHERE l.id = :loadoutId)")
  Optional<UUID> findOwnerOf(@Param("loadoutId") UUID loadoutId);

  /**
   * Lists who holds a ship of some types.
   *
   * @param shipTypeIds the ship types
   * @return each owner once
   */
  @Query("SELECT DISTINCT s.owner.id FROM Ship s WHERE s.shipType.id IN :shipTypeIds")
  List<UUID> findOwnersOfTypes(@Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Reads the counter of a loadout's equipment as it is committed at present.
   *
   * @param loadoutId the loadout
   * @return the counter, or nothing when the loadout is gone
   */
  @Query("SELECT l.equipmentVersion FROM Loadout l WHERE l.id = :loadoutId")
  Optional<Long> findEquipmentVersion(@Param("loadoutId") UUID loadoutId);

  /**
   * Lists a member's ships of one type, loaners included, with their number of loadouts.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param shipTypeId the ship type
   * @return the ships by name
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.TakeOverShipDto(
        s.id, s.name, (SELECT count(l) FROM Loadout l WHERE l.shipId = s.id))
      FROM Ship s WHERE s.owner.id = :ownerId AND s.shipType.id = :shipTypeId
      ORDER BY s.name NULLS LAST, s.id
      """)
  List<TakeOverShipDto> findTakeOverShips(
      @Param("ownerId") UUID ownerId, @Param("shipTypeId") UUID shipTypeId);

  /**
   * Lists the loadouts on ships of some types.
   *
   * @param shipTypeIds the ship types
   * @return the ids of the loadouts
   */
  @Query(
      "SELECT l.id FROM Loadout l JOIN Ship s ON s.id = l.shipId"
          + " WHERE s.shipType.id IN :shipTypeIds")
  List<UUID> findIdsOfTypes(@Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /** One header per loadout aliased {@code l} on a ship aliased {@code s}. */
  String HEADERS =
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutHeader(
        l.id, s.id, s.owner.id, s.shipType.id, l.paintItemId, l.equipmentVersion)
      FROM Loadout l JOIN Ship s ON s.id = l.shipId
      """;

  /** How many items {@link #findHeadersNamingAny} asks for at a time. */
  int ITEMS_PER_QUERY = 500;

  /** Keeps the loadouts of one ship type together. */
  String BY_TYPE = " ORDER BY s.shipType.id, l.id";

  /**
   * Lists every loadout.
   *
   * @return the headers, those of one ship type together
   */
  @Query(HEADERS + BY_TYPE)
  List<LoadoutHeader> findHeaders();

  /**
   * Lists the loadouts of some ships.
   *
   * @param shipIds the ships
   * @return the headers, those of one ship type together
   */
  @Query(HEADERS + " WHERE s.id IN :shipIds" + BY_TYPE)
  List<LoadoutHeader> findHeadersOf(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Lists the loadouts that hold some items in a slot or as their paint.
   *
   * @param itemIds the items; never empty
   * @return the headers, those of one ship type together
   */
  @Query(
      HEADERS
          + " WHERE l.paintItemId IN :itemIds OR EXISTS (SELECT 1 FROM LoadoutEntry e"
          + " WHERE e.loadoutId = l.id AND e.itemId IN :itemIds)"
          + BY_TYPE)
  List<LoadoutHeader> findHeadersNaming(@Param("itemIds") Collection<UUID> itemIds);

  /**
   * Lists the loadouts that hold one of any number of items, asking for {@link #ITEMS_PER_QUERY} at
   * a time.
   *
   * @param itemIds the items
   * @return the headers, each loadout once
   */
  default Collection<LoadoutHeader> findHeadersNamingAny(Collection<UUID> itemIds) {
    return itemIds.stream()
        .gather(Gatherers.windowFixed(ITEMS_PER_QUERY))
        .map(this::findHeadersNaming)
        .flatMap(List::stream)
        .collect(
            Collectors.toMap(LoadoutHeader::loadoutId, Function.identity(), (first, _) -> first))
        .values();
  }

  /**
   * Reads the headers of some loadouts of a member.
   *
   * @param ids the loadouts
   * @param ownerId the member
   * @return the headers of those that are on a ship of the member
   */
  @Query(HEADERS + " WHERE l.id IN :ids AND s.owner.id = :ownerId")
  List<LoadoutHeader> findHeadersOfOwner(
      @Param("ids") Collection<UUID> ids, @Param("ownerId") UUID ownerId);

  /**
   * Reads the type and the mark of some ships, those without a loadout included.
   *
   * @param shipIds the ships
   * @return the ships the hangar holds
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.FlownShip(
        s.id, s.shipType.id, a.loadoutId)
      FROM Ship s LEFT JOIN ActiveLoadout a ON a.id = s.id WHERE s.id IN :shipIds
      """)
  List<FlownShip> findFlownShips(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Lists the loadouts of some ships as their owner chooses among them.
   *
   * @param shipIds the ships
   * @return the loadouts, those of each ship oldest first
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.ChoosableLoadoutDto(
        l.shipId, l.id, l.name, CASE WHEN a.loadoutId = l.id THEN true ELSE false END)
      FROM Loadout l LEFT JOIN ActiveLoadout a ON a.id = l.shipId
      WHERE l.shipId IN :shipIds ORDER BY l.createdAt, l.id
      """)
  List<ChoosableLoadoutDto> findChoosableOf(@Param("shipIds") Collection<UUID> shipIds);

  /**
   * Lists a ship's loadouts.
   *
   * @param shipId the ship
   * @return its loadouts, oldest first
   */
  List<Loadout> findByShipIdOrderByCreatedAtAscIdAsc(UUID shipId);

  /**
   * Tells whether a loadout belongs to a ship.
   *
   * @param id the loadout
   * @param shipId the ship
   * @return {@code true} when the ship has that loadout
   */
  boolean existsByIdAndShipId(UUID id, UUID shipId);

  /**
   * Locks the ship a loadout of a member belongs to; another member's loadout is neither told from
   * a missing one nor locked.
   *
   * @param id the loadout
   * @param ownerId the member's {@code app_user.id}
   * @return the ship, locked for this transaction, if the member holds one with that loadout
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "SELECT s FROM Ship s WHERE s.owner.id = :ownerId"
          + " AND s.id = (SELECT l.shipId FROM Loadout l WHERE l.id = :id)")
  Optional<Ship> lockShipOf(@Param("id") UUID id, @Param("ownerId") UUID ownerId);

  /**
   * Locks the ship a loadout belongs to, whoever holds it.
   *
   * @param id the loadout
   * @return the ship, locked for this transaction, if there is such a loadout
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.id = (SELECT l.shipId FROM Loadout l WHERE l.id = :id)")
  Optional<Ship> lockShipOf(@Param("id") UUID id);

  /**
   * Finds a loadout of a ship whose name differs from the given one at most in case, by the
   * database's own lower case, which the unique index uses as well.
   *
   * @param shipId the ship
   * @param name the name
   * @return the id of the loadout with that name
   */
  @Query("SELECT l.id FROM Loadout l WHERE l.shipId = :shipId AND LOWER(l.name) = LOWER(:name)")
  Optional<UUID> findIdByShipIdAndName(@Param("shipId") UUID shipId, @Param("name") String name);

  /**
   * Spells names in the database's own lower case, by which the unique index compares them.
   *
   * @param names the names
   * @return the names in lower case, in the same order
   */
  @Query(
      value =
          "SELECT lower(given.name) FROM unnest(CAST(:names AS text[]))"
              + " WITH ORDINALITY AS given (name, place) ORDER BY given.place",
      nativeQuery = true)
  List<String> lowerCased(@Param("names") String[] names);

  /**
   * Gives a loadout a name no member sees, until the transaction gives it its own; no counter
   * rises. Clears the persistence context.
   *
   * @param id the loadout
   * @param name the name meanwhile
   * @return the number of loadouts renamed
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE Loadout l SET l.name = :name WHERE l.id = :id")
  int park(@Param("id") UUID id, @Param("name") String name);

  /**
   * Changes a loadout's name and Erkul link and raises their counter, when the counter is the one
   * the caller last saw. Clears the persistence context.
   *
   * @param id the loadout
   * @param name the new name
   * @param erkulUrl the new link, or {@code null} for none
   * @param expectedVersion the counter the caller last saw
   * @param now the time of the change
   * @return {@code 1} when the label was changed, {@code 0} when the counter did not match
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      UPDATE Loadout l SET l.name = :name, l.erkulUrl = :erkulUrl,
        l.labelVersion = l.labelVersion + 1, l.updatedAt = :now
      WHERE l.id = :id AND l.labelVersion = :expectedVersion
      """)
  int changeLabelIfVersionMatches(
      @Param("id") UUID id,
      @Param("name") String name,
      @Param("erkulUrl") @Nullable String erkulUrl,
      @Param("expectedVersion") long expectedVersion,
      @Param("now") Instant now);

  /**
   * Finds a loadout of a member's ship.
   *
   * @param id the loadout
   * @param ownerId the member's {@code app_user.id}
   * @return the loadout, if a ship of the member has it
   */
  @Query(
      "SELECT l FROM Loadout l JOIN Ship s ON s.id = l.shipId"
          + " WHERE l.id = :id AND s.owner.id = :ownerId")
  Optional<Loadout> findHeldBy(@Param("id") UUID id, @Param("ownerId") UUID ownerId);

  /**
   * Finds a loadout of a member's ship of one type.
   *
   * @param id the loadout
   * @param ownerId the member's {@code app_user.id}
   * @param shipTypeId the ship type
   * @return the loadout, if a ship of the member of that type has it
   */
  @Query(
      "SELECT l FROM Loadout l JOIN Ship s ON s.id = l.shipId"
          + " WHERE l.id = :id AND s.owner.id = :ownerId AND s.shipType.id = :shipTypeId")
  Optional<Loadout> findHeldOfType(
      @Param("id") @Nullable UUID id,
      @Param("ownerId") UUID ownerId,
      @Param("shipTypeId") UUID shipTypeId);

  /**
   * Lists the loadouts of a member's ships of one type.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param shipTypeId the ship type
   * @param firstShipId the ship whose loadouts come first, or {@code null} for none
   * @param limit the most rows to read
   * @return the loadouts with their ships
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.ComparableLoadoutDto(
        l.id, l.name, s.id, s.name)
      FROM Loadout l JOIN Ship s ON s.id = l.shipId
      WHERE s.owner.id = :ownerId AND s.shipType.id = :shipTypeId
      ORDER BY CASE WHEN s.id = :firstShipId THEN 0 ELSE 1 END, LOWER(l.name), l.id
      """)
  List<ComparableLoadoutDto> findComparable(
      @Param("ownerId") UUID ownerId,
      @Param("shipTypeId") UUID shipTypeId,
      @Param("firstShipId") @Nullable UUID firstShipId,
      Limit limit);

  /**
   * Changes a loadout's paint, stamps the Build and raises the equipment counter, when the counter
   * is the one the caller last saw. Clears the persistence context.
   *
   * @param id the loadout
   * @param paintItemId the paint, or {@code null} for the factory one
   * @param buildVersion the Build of the last applied P4K import, or {@code null} without one
   * @param expectedVersion the counter the caller last saw
   * @param now the time of the change
   * @return {@code 1} when the loadout was changed, {@code 0} when the counter did not match
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      UPDATE Loadout l SET l.paintItemId = :paintItemId, l.buildVersion = :buildVersion,
        l.equipmentVersion = l.equipmentVersion + 1, l.updatedAt = :now
      WHERE l.id = :id AND l.equipmentVersion = :expectedVersion
      """)
  int changeEquipmentIfVersionMatches(
      @Param("id") UUID id,
      @Param("paintItemId") @Nullable UUID paintItemId,
      @Param("buildVersion") @Nullable String buildVersion,
      @Param("expectedVersion") long expectedVersion,
      @Param("now") Instant now);

  /**
   * Counts the loadouts of every ship of a member, loaners included.
   *
   * @param ownerId the member's {@code app_user.id}
   * @return the number of loadouts
   */
  @Query(
      "SELECT COUNT(l) FROM Loadout l JOIN Ship s ON s.id = l.shipId WHERE s.owner.id = :ownerId")
  long countByOwnerId(@Param("ownerId") UUID ownerId);
}
