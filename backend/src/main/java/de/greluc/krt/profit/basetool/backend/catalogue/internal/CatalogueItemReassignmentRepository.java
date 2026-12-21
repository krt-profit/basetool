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
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Moves the recipe, loadout, item-loadout, paint, shop, default-mount, fuel-capacity and
 * perk-reward references inside the catalogue module during a verified item reconciliation.
 */
interface CatalogueItemReassignmentRepository extends Repository<GameItem, UUID> {

  /**
   * Repoints blueprint rows and bumps their optimistic-lock versions.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return affected recipe rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE blueprint SET output_item_id = :survivorId,
            version = version + 1, updated_at = CURRENT_TIMESTAMP
          WHERE output_item_id = :retiredId
          """,
      nativeQuery = true)
  int blueprints(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Repoints blueprint_ingredient rows and bumps their optimistic-lock versions.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return affected recipe rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE blueprint_ingredient SET game_item_id = :survivorId,
            version = version + 1, updated_at = CURRENT_TIMESTAMP
          WHERE game_item_id = :retiredId
          """,
      nativeQuery = true)
  int ingredients(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Repoints the loadout ports that hold the retired item by default and removes the digests of
   * their trees, so the next APPLY rewrites them (REQ-P4K-040).
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return affected ports
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          WITH stale_digest AS (
            DELETE FROM ship_type_loadout_digest
            WHERE ship_type_id IN
              (SELECT held.ship_type_id FROM ship_type_loadout_port held
               WHERE held.game_item_id = :retiredId))
          UPDATE ship_type_loadout_port SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
          """,
      nativeQuery = true)
  int loadoutPorts(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Repoints the ports of item trees that hold the retired item by default and removes the digests
   * of their trees, so the next APPLY rewrites them (REQ-P4K-101).
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return affected ports
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          WITH stale_digest AS (
            DELETE FROM game_item_loadout_digest
            WHERE game_item_id IN
              (SELECT held.owner_item_id FROM game_item_loadout_port held
               WHERE held.game_item_id = :retiredId))
          UPDATE game_item_loadout_port SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
          """,
      nativeQuery = true)
  int itemLoadoutPorts(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired item's own port tree and its digest onto the survivor (REQ-P4K-101); a
   * survivor with a tree of its own keeps it, and the retired tree stays with the retired item.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved ports
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          WITH moved_digest AS (
            UPDATE game_item_loadout_digest SET game_item_id = :survivorId
            WHERE game_item_id = :retiredId
              AND NOT EXISTS (SELECT 1 FROM game_item_loadout_port held
                              WHERE held.owner_item_id = :survivorId)
              AND NOT EXISTS (SELECT 1 FROM game_item_loadout_digest kept
                              WHERE kept.game_item_id = :survivorId))
          UPDATE game_item_loadout_port SET owner_item_id = :survivorId
          WHERE owner_item_id = :retiredId
            AND NOT EXISTS (SELECT 1 FROM game_item_loadout_port held
                            WHERE held.owner_item_id = :survivorId)
          """,
      nativeQuery = true)
  int itemLoadoutTree(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired paint's ship links onto the survivor (REQ-P4K-041); a link the survivor
   * already holds stays with the retired item and goes with it.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved links
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE ship_type_paint SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
            AND ship_type_id NOT IN
              (SELECT held.ship_type_id FROM ship_type_paint held
               WHERE held.game_item_id = :survivorId)
          """,
      nativeQuery = true)
  int paints(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired item's shop rows onto the survivor (REQ-P4K-044); a shop that already lists
   * the survivor keeps its row, and the retired item's row goes with it.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE shop_item SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
            AND shop_id NOT IN
              (SELECT held.shop_id FROM shop_item held WHERE held.game_item_id = :survivorId)
          """,
      nativeQuery = true)
  int shopItems(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired item's default mounts onto the survivor (REQ-P4K-084); a vehicle the survivor
   * already has mounts on keeps the survivor's row, and the retired item's row goes with it.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE game_item_default_mount SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
            AND vehicle_guid NOT IN
              (SELECT held.vehicle_guid FROM game_item_default_mount held
               WHERE held.game_item_id = :survivorId)
          """,
      nativeQuery = true)
  int defaultMounts(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired item's fuel tank capacity onto the survivor (REQ-P4K-100) unless the survivor
   * has one; a retired row the survivor's row outranks goes with the retired item.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE game_item_fuel_capacity SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
            AND NOT EXISTS
              (SELECT 1 FROM game_item_fuel_capacity held WHERE held.game_item_id = :survivorId)
          """,
      nativeQuery = true)
  int fuelCapacity(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired item's mining laser values onto the survivor (REQ-P4K-105) unless the
   * survivor has them; a retired row the survivor's row outranks goes with the retired item.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE game_item_mining_laser SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
            AND NOT EXISTS
              (SELECT 1 FROM game_item_mining_laser held WHERE held.game_item_id = :survivorId)
          """,
      nativeQuery = true)
  int miningLaser(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired item's tags onto the survivor (REQ-P4K-102) unless the survivor has them; a
   * retired row the survivor's row outranks goes with the retired item.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE game_item_tags SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
            AND NOT EXISTS
              (SELECT 1 FROM game_item_tags held WHERE held.game_item_id = :survivorId)
          """,
      nativeQuery = true)
  int itemTags(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the retired item's port definitions onto the survivor (REQ-P4K-112) unless the survivor
   * has its own; ports the survivor's outrank go with the retired item.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE game_item_port SET game_item_id = :survivorId
          WHERE game_item_id = :retiredId
            AND NOT EXISTS
              (SELECT 1 FROM game_item_port held WHERE held.game_item_id = :survivorId)
          """,
      nativeQuery = true)
  int itemPorts(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves each item fact of the retired item onto the survivor (REQ-P4K-111) unless the survivor
   * has that fact; a retired row the survivor's row outranks goes with the retired item.
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved rows
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE game_item_fact moved SET game_item_id = :survivorId
          WHERE moved.game_item_id = :retiredId
            AND NOT EXISTS
              (SELECT 1 FROM game_item_fact held
               WHERE held.game_item_id = :survivorId AND held.fact = moved.fact)
          """,
      nativeQuery = true)
  int itemFacts(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the reward of every perk that rewards the retired item onto the survivor (REQ-P4K-090).
   *
   * @param retiredId retired catalogue item
   * @param survivorId canonical catalogue item
   * @return moved perks
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE reputation_perk SET reward_item_id = :survivorId
          WHERE reward_item_id = :retiredId
          """,
      nativeQuery = true)
  int perkRewards(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);
}
