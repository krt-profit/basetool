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

import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Withdraws the origins of the rows an item table keeps although the catalogue does not confirm
 * them (REQ-P4K-085): a row without an origin counts as encrypted, so it leaves the public exchange
 * until an APPLY attests it again.
 *
 * @param entityManager the run's entity manager
 * @param entity the row type, which holds its origin in {@code p4kValueOrigin}
 * @param itemPath the path of the item's id, or of its game GUID, in a row
 */
record P4kItemAttestations(
    @NotNull EntityManager entityManager, @NotNull Class<?> entity, @NotNull String itemPath) {

  /**
   * Withdraws the origins of every row of some items.
   *
   * @param itemIds what {@code itemPath} holds for these items
   */
  void withdraw(@NotNull Collection<UUID> itemIds) {
    String update =
        ("UPDATE %s row SET row.p4kValueOrigin = NULL"
                + " WHERE row.p4kValueOrigin IS NOT NULL AND row.%s IN :ids")
            .formatted(entity.getSimpleName(), itemPath);
    P4kLinkDiff.inChunks(
        List.copyOf(itemIds),
        ids -> entityManager.createQuery(update).setParameter("ids", ids).executeUpdate());
  }

  /**
   * Withdraws the origins of every row whose item is none of the listed ones.
   *
   * @param listed the ids of the items the catalogue lists
   */
  void withdrawUnlisted(@NotNull Set<UUID> listed) {
    String attested =
        "SELECT DISTINCT row.%s FROM %s row WHERE row.p4kValueOrigin IS NOT NULL"
            .formatted(itemPath, entity.getSimpleName());
    withdraw(
        entityManager
            .createQuery(attested, UUID.class)
            .getResultStream()
            .filter(itemId -> !listed.contains(itemId))
            .toList());
  }
}
