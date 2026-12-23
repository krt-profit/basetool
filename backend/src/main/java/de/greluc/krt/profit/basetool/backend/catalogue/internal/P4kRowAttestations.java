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
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Withdraws the origins of the rows a table keeps although the catalogue does not confirm them
 * (REQ-P4K-085): a row without an origin counts as encrypted, so it leaves the public exchange
 * until an APPLY attests it again.
 *
 * @param entityManager the run's entity manager
 * @param entity the row type
 * @param ownerPath the path of the owner's id in a row
 * @param originFields the fields of a row that hold an origin
 */
record P4kRowAttestations(
    @NotNull EntityManager entityManager,
    @NotNull Class<?> entity,
    @NotNull String ownerPath,
    @NotNull @Unmodifiable List<String> originFields) {

  /** The field that holds the one origin of a row. */
  private static final String ORIGIN = "p4kValueOrigin";

  /**
   * Binds a table whose rows hold one origin.
   *
   * @param entityManager the run's entity manager
   * @param entity the row type
   * @param ownerPath the path of the owner's id in a row
   */
  P4kRowAttestations(
      @NotNull EntityManager entityManager, @NotNull Class<?> entity, @NotNull String ownerPath) {
    this(entityManager, entity, ownerPath, List.of(ORIGIN));
  }

  /**
   * Withdraws the origins of every row of some owners.
   *
   * @param ownerIds the owners' ids
   */
  void withdraw(@NotNull Collection<UUID> ownerIds) {
    String cleared =
        originFields.stream().map("row.%s = NULL"::formatted).collect(Collectors.joining(", "));
    String update =
        "UPDATE %s row SET %s WHERE (%s) AND row.%s IN :ids"
            .formatted(entity.getSimpleName(), cleared, attested(), ownerPath);
    P4kLinkDiff.inChunks(
        List.copyOf(ownerIds),
        ids -> entityManager.createQuery(update).setParameter("ids", ids).executeUpdate());
  }

  /**
   * Withdraws the origins of every row whose owner is none of the listed ones.
   *
   * @param listed the ids of the owners the catalogue lists
   * @return the owners that had an attested row
   */
  @NotNull
  @Unmodifiable
  List<UUID> withdrawUnlisted(@NotNull Set<UUID> listed) {
    String owners =
        "SELECT DISTINCT row.%s FROM %s row WHERE %s"
            .formatted(ownerPath, entity.getSimpleName(), attested());
    List<UUID> unlisted =
        entityManager
            .createQuery(owners, UUID.class)
            .getResultStream()
            .filter(ownerId -> !listed.contains(ownerId))
            .toList();
    withdraw(unlisted);
    return unlisted;
  }

  /**
   * Builds the condition of a row with an origin.
   *
   * @return the JPQL condition
   */
  @NotNull
  private String attested() {
    return originFields.stream()
        .map("row.%s IS NOT NULL"::formatted)
        .collect(Collectors.joining(" OR "));
  }
}
