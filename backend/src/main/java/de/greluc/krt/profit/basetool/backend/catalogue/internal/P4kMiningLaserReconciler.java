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

import static java.util.stream.Collectors.toUnmodifiableSet;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaser;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaserRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kMiningLaser;
import jakarta.persistence.EntityManager;
import java.util.Objects;
import java.util.UUID;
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
@Component
class P4kMiningLaserReconciler extends P4kItemRowReconciler<GameItemMiningLaser, P4kMiningLaser> {

  /** The prefix of the catalogue field an unreadable value is reported under. */
  static final String FIELD_PREFIX = "miningLasers.";

  /**
   * Wires the reconciler to its table.
   *
   * @param laserRepository the stored lasers
   * @param entityManager the run's entity manager
   */
  P4kMiningLaserReconciler(
      @NotNull GameItemMiningLaserRepository laserRepository,
      @NotNull EntityManager entityManager) {
    super(laserRepository, entityManager, "mining lasers");
  }

  @Override
  boolean listsEveryValue(@NotNull P4kCatalogueHead head) {
    return head.isComplete(P4kCatalogue.MINING_LASERS);
  }

  @Override
  @NotNull
  P4kItemReading<P4kMiningLaser> read(@NotNull P4kItemDto item) {
    P4kMiningLaser laser = item.miningLaser();
    if (laser != null && !laser.unreadable().isEmpty()) {
      return new P4kItemReading.Unknown<>(
          laser.unreadable().stream()
              .map(path -> FIELD_PREFIX + path)
              .collect(toUnmodifiableSet()));
    }
    return laser == null || !laser.statesValue()
        ? new P4kItemReading.None<>()
        : new P4kItemReading.Stated<>(laser);
  }

  @Override
  @NotNull
  UUID itemId(@NotNull GameItemMiningLaser row) {
    return row.getGameItemId();
  }

  @Override
  boolean holds(@NotNull GameItemMiningLaser row, @NotNull P4kMiningLaser laser) {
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

  @Override
  @NotNull
  GameItemMiningLaser create(@NotNull UUID itemId, @NotNull P4kMiningLaser laser) {
    return new GameItemMiningLaser(
        itemId,
        laser.throttleMinimum(),
        laser.instability(),
        laser.optimalWindowSize(),
        laser.optimalWindowRate(),
        laser.resistance(),
        laser.shatterDamage(),
        laser.clusterFactor(),
        laser.catastrophicWindowRate(),
        laser.inertFilter(),
        laser.origin());
  }
}
