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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaser;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaserRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kMiningLaser;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_mining_laser} in step with the catalogue's mining lasers (REQ-P4K-105). An
 * APPLY writes only while the catalogue lists every item's mining laser ({@link
 * P4kCatalogue#MINING_LASERS}): it stores each listed laser's changed values, removes the row of a
 * listed item without a laser that states a value, keeps the row of one with a value it cannot
 * read, and a complete item kind also removes the rows of items it no longer lists. Any other run
 * keeps the stored rows. Every run reports each unreadable value as an unknown value of the item.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kMiningLaserReconciler {

  /** The prefix of the catalogue field an unreadable value is reported under. */
  static final String FIELD_PREFIX = "miningLasers.";

  /** The value an unreadable value is reported with. */
  static final String UNREADABLE = "unreadable";

  private final GameItemMiningLaserRepository laserRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles the mining lasers of a run; items must be reconciled first. Every run reports each
   * unreadable value, a preview writes nothing.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    for (P4kItemDto item : catalogue.items()) {
      P4kMiningLaser laser = item.miningLaser();
      if (laser != null) {
        for (String path : new TreeSet<>(laser.unreadable())) {
          context.getReport().unknownValue(P4kKind.ITEM, item, FIELD_PREFIX + path, UNREADABLE);
        }
      }
    }
    if (!context.isApply() || !catalogue.head().isComplete(P4kCatalogue.MINING_LASERS)) {
      return;
    }
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, GameItemMiningLaser> stored = new HashMap<>();
    laserRepository.findAll().forEach(row -> stored.put(row.getGameItemId(), row));
    Set<UUID> listed = new HashSet<>();
    List<GameItemMiningLaser> fresh = new ArrayList<>();
    List<GameItemMiningLaser> outdated = new ArrayList<>();
    int changed = 0;
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      if (itemId == null || !listed.add(itemId)) {
        continue;
      }
      GameItemMiningLaser current = stored.get(itemId);
      P4kMiningLaser laser = item.miningLaser();
      if (laser != null && !laser.unreadable().isEmpty()) {
        continue;
      }
      if (laser == null || !laser.statesValue()) {
        if (current != null) {
          outdated.add(current);
        }
        continue;
      }
      if (current == null) {
        GameItemMiningLaser row = new GameItemMiningLaser();
        row.setGameItemId(itemId);
        write(row, laser);
        fresh.add(row);
      } else if (!holds(current, laser)) {
        write(current, laser);
        changed++;
      }
    }
    if (catalogue.head().isComplete(P4kKind.ITEM) && !catalogue.items().isEmpty()) {
      stored.forEach((itemId, row) -> {
        if (!listed.contains(itemId)) {
          outdated.add(row);
        }
      });
    }
    outdated.forEach(entityManager::remove);
    fresh.forEach(entityManager::persist);
    entityManager.flush();
    log.info(
        "P4K mining lasers stored: {} written, {} changed, {} deleted",
        fresh.size(),
        changed,
        outdated.size());
  }

  /**
   * Tells whether a stored row holds a laser's values with their origin.
   *
   * @param row the stored row
   * @param laser the catalogue's laser
   * @return {@code true} when every value and the origin are equal
   */
  private static boolean holds(@NotNull GameItemMiningLaser row, @NotNull P4kMiningLaser laser) {
    return Objects.equals(row.getThrottleMinimum(), laser.throttleMinimum())
        && Objects.equals(row.getInstability(), laser.instability())
        && Objects.equals(row.getOptimalWindowSize(), laser.optimalWindowSize())
        && Objects.equals(row.getOptimalWindowRate(), laser.optimalWindowRate())
        && Objects.equals(row.getResistance(), laser.resistance())
        && Objects.equals(row.getShatterDamage(), laser.shatterDamage())
        && Objects.equals(row.getClusterFactor(), laser.clusterFactor())
        && Objects.equals(row.getCatastrophicWindowRate(), laser.catastrophicWindowRate())
        && Objects.equals(row.getInertFilter(), laser.inertFilter())
        && row.getP4kValueOrigin() == laser.origin();
  }

  /**
   * Writes a laser's values with their origin into a row.
   *
   * @param row the row
   * @param laser the catalogue's laser
   */
  private static void write(@NotNull GameItemMiningLaser row, @NotNull P4kMiningLaser laser) {
    row.setThrottleMinimum(laser.throttleMinimum());
    row.setInstability(laser.instability());
    row.setOptimalWindowSize(laser.optimalWindowSize());
    row.setOptimalWindowRate(laser.optimalWindowRate());
    row.setResistance(laser.resistance());
    row.setShatterDamage(laser.shatterDamage());
    row.setClusterFactor(laser.clusterFactor());
    row.setCatastrophicWindowRate(laser.catastrophicWindowRate());
    row.setInertFilter(laser.inertFilter());
    row.setP4kValueOrigin(laser.origin());
  }
}
