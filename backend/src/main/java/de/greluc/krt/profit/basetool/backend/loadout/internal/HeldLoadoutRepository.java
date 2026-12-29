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

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the loadouts of one member with their ships' marks. */
@org.springframework.stereotype.Repository
public interface HeldLoadoutRepository extends Repository<Loadout, UUID> {

  /** The loadouts aliased {@code l} on the ships of a member. */
  String HELD =
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.HeldLoadout(
        l.id, s.id, s.owner.id, s.shipType.id, l.name, l.erkulUrl, l.paintItemId, l.buildVersion,
        l.labelVersion, l.equipmentVersion, a.loadoutId, a.markedAt, a.markVersion)
      FROM Loadout l JOIN Ship s ON s.id = l.shipId LEFT JOIN ActiveLoadout a ON a.id = s.id
      WHERE s.owner.id = :ownerId AND
      """;

  /** The order of a page. */
  String BY_ID = " ORDER BY l.id";

  /**
   * Reads a page of a member's loadouts.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param after the id the page starts after
   * @param limit the most loadouts to read
   * @return the loadouts by id
   */
  @Query(HELD + " l.id > :after" + BY_ID)
  List<HeldLoadout> findPage(
      @Param("ownerId") UUID ownerId, @Param("after") UUID after, Limit limit);

  /**
   * Reads some of a member's loadouts.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param ids the loadouts
   * @return those the member has, by id
   */
  @Query(HELD + " l.id IN :ids" + BY_ID)
  List<HeldLoadout> findByIds(@Param("ownerId") UUID ownerId, @Param("ids") Collection<UUID> ids);

  /**
   * Reads the loadouts of some of a member's ships.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param shipIds the ships
   * @return the loadouts of those the member has, by id
   */
  @Query(HELD + " s.id IN :shipIds" + BY_ID)
  List<HeldLoadout> findOnShips(
      @Param("ownerId") UUID ownerId, @Param("shipIds") Collection<UUID> shipIds);

  /**
   * Counts a member's loadouts.
   *
   * @param ownerId the member's {@code app_user.id}
   * @return the number of loadouts
   */
  @Query(
      "SELECT COUNT(l) FROM Loadout l JOIN Ship s ON s.id = l.shipId WHERE s.owner.id = :ownerId")
  long countHeldBy(@Param("ownerId") UUID ownerId);

  /**
   * Finds a loadout of one of a member's ships by its name, ignoring case.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param shipId the ship
   * @param name the name
   * @return the loadout's id
   */
  @Query(
      """
      SELECT l.id FROM Loadout l JOIN Ship s ON s.id = l.shipId
      WHERE s.owner.id = :ownerId AND s.id = :shipId AND LOWER(l.name) = LOWER(:name)
      """)
  Optional<UUID> findIdNamed(
      @Param("ownerId") UUID ownerId, @Param("shipId") UUID shipId, @Param("name") String name);

  /**
   * Reads the mark of one of a member's ships.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param shipId the ship
   * @return the mark, if the member has the ship and it ever had one
   */
  @Query(
      "SELECT a FROM ActiveLoadout a JOIN Ship s ON s.id = a.id"
          + " WHERE s.owner.id = :ownerId AND s.id = :shipId")
  Optional<ActiveLoadout> findMark(@Param("ownerId") UUID ownerId, @Param("shipId") UUID shipId);

  /**
   * Reads the marks of some of a member's ships.
   *
   * @param ownerId the member's {@code app_user.id}
   * @param shipIds the ships
   * @return the marks of those the member has that ever had one
   */
  @Query(
      "SELECT a FROM ActiveLoadout a JOIN Ship s ON s.id = a.id"
          + " WHERE s.owner.id = :ownerId AND s.id IN :shipIds")
  List<ActiveLoadout> findMarks(
      @Param("ownerId") UUID ownerId, @Param("shipIds") Collection<UUID> shipIds);
}
