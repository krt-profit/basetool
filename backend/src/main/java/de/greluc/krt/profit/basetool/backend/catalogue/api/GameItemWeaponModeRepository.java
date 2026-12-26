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

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for {@link GameItemWeaponMode}, the stored base values of a weapon per
 * fire mode and ammunition.
 */
@Repository
public interface GameItemWeaponModeRepository extends JpaRepository<GameItemWeaponMode, UUID> {

  /**
   * Returns the entries of one weapon in list order.
   *
   * @param gameItemId the game item's id
   * @return the entries ordered by position, empty when none is stored
   */
  List<GameItemWeaponMode> findByGameItemIdOrderByPosition(UUID gameItemId);

  /**
   * Returns the entries of several weapons in one query.
   *
   * @param gameItemIds the game items' ids
   * @return the entries in no particular order, empty when none is stored
   */
  List<GameItemWeaponMode> findByGameItemIdIn(Collection<UUID> gameItemIds);

  /**
   * Deletes every entry of some weapons in one statement.
   *
   * @param gameItemIds the weapons whose entries go; never empty
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM GameItemWeaponMode m WHERE m.gameItem.id IN :gameItemIds")
  void deleteByItems(@Param("gameItemIds") Collection<UUID> gameItemIds);

  /**
   * Counts the weapons with at least one entry that states a projectile's or a beam's value; a tool
   * whose entries state tool values only is not counted.
   *
   * @return the number of distinct game items with such a {@code game_item_weapon_mode} row
   */
  @Query(
      """
      SELECT COUNT(DISTINCT m.gameItem) FROM GameItemWeaponMode m
      WHERE m.pellets IS NOT NULL OR m.damagePerPellet IS NOT NULL OR m.fireRate IS NOT NULL
         OR m.damagePerSecond IS NOT NULL OR m.fullDamageRange IS NOT NULL
         OR m.zeroDamageRange IS NOT NULL
      """)
  long countWeapons();

  /**
   * Counts the weapons of one item type whose entries belong to more than one fire mode; several
   * entries of one mode, such as one per ammunition, count as one.
   *
   * @param type the item type as the game files spell it
   * @return the number of such game items
   */
  @Query(
      """
      SELECT COUNT(DISTINCT m.gameItem) FROM GameItemWeaponMode m
      WHERE m.gameItem.p4kType = :type
        AND EXISTS (SELECT 1 FROM GameItemWeaponMode other
                    WHERE other.gameItem = m.gameItem AND other.modeIndex <> m.modeIndex)
      """)
  long countWeaponsWithSeveralFireModes(@Param("type") String type);

  /**
   * Counts the entries that state a projectile's damage and its flight distance.
   *
   * @return the number of such {@code game_item_weapon_mode} rows
   */
  @Query(
      """
      SELECT COUNT(m) FROM GameItemWeaponMode m
      WHERE m.damagePerPellet IS NOT NULL AND m.flightDistance IS NOT NULL
      """)
  long countProjectileModesWithFlightDistance();

  /**
   * Counts the entries that state a projectile's damage but no flight distance, the catalogue
   * leaving the projectile's speed or lifetime unread.
   *
   * @return the number of such {@code game_item_weapon_mode} rows
   */
  @Query(
      """
      SELECT COUNT(m) FROM GameItemWeaponMode m
      WHERE m.damagePerPellet IS NOT NULL AND m.flightDistance IS NULL
      """)
  long countProjectileModesWithoutFlightDistance();
}
