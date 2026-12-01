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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.jetbrains.annotations.NotNull;

/**
 * {@code EntityManager}-backed implementation of {@link ShipRepositoryAssignmentLockFragment},
 * wired into {@link ShipRepository} by Spring Data's {@code Impl} naming convention.
 */
@RequiredArgsConstructor
public class ShipRepositoryAssignmentLockFragmentImpl
    implements ShipRepositoryAssignmentLockFragment {

  /**
   * Selects the ship's id only: an entity result would compare the version of a ship the
   * persistence context holds and refuse a newer committed row with an optimistic-lock conflict.
   */
  private static final String LOCK = "SELECT s.id FROM Ship s WHERE s.id = :id";

  private final EntityManager entityManager;

  /**
   * Takes the share lock in one statement of its own, then rereads a ship the persistence context
   * held initialized from before the lock; a ship it did not hold comes back as a reference that
   * loads on first use, after the lock.
   *
   * @param id the ship's id
   * @return the ship, locked in share mode for this transaction, or empty when it does not exist
   */
  @NotNull
  @Override
  public Optional<Ship> lockForAssignment(@NotNull UUID id) {
    boolean absent =
        entityManager
            .createQuery(LOCK, UUID.class)
            .setParameter("id", id)
            .setLockMode(LockModeType.PESSIMISTIC_READ)
            .getResultList()
            .isEmpty();
    if (absent) {
      return Optional.empty();
    }
    Ship ship = entityManager.getReference(Ship.class, id);
    if (Hibernate.isInitialized(ship)) {
      entityManager.refresh(ship);
    }
    return Optional.of(ship);
  }
}
