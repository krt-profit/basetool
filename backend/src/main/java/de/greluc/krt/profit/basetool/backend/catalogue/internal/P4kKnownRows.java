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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the P4K-known rows of a kind as the run leaves them (REQ-P4K-007): a preview, whose writes
 * no query sees, leaves out the rows it merges and gives each other row the GUID it stamps.
 */
final class P4kKnownRows {

  /** Non-instantiable holder of static helpers. */
  private P4kKnownRows() {}

  /**
   * Reads the rows of a kind.
   *
   * @param entityManager the run's entity manager
   * @param query one of the kind's {@link P4kSweepTarget} queries
   * @param kind the kind
   * @param context the run
   * @return the rows
   */
  @NotNull
  static List<P4kKnownRow> read(
      @NotNull EntityManager entityManager,
      @NotNull String query,
      @NotNull P4kKind kind,
      @NotNull P4kImportContext context) {
    List<P4kKnownRow> stored = entityManager.createQuery(query, P4kKnownRow.class).getResultList();
    if (context.isApply()) {
      return stored;
    }
    Map<UUID, UUID> stamped = new HashMap<>();
    context
        .stampedRows(kind)
        .values()
        .forEach(row -> {
          UUID guid = context.p4kUuid(kind, row);
          if (row.getId() != null && guid != null) {
            stamped.put(row.getId(), guid);
          }
        });
    return stored.stream()
        .filter(row -> !context.isMergedAway(kind, row.id()))
        .map(row ->
            new P4kKnownRow(
                row.id(),
                stamped.getOrDefault(row.id(), row.guid()),
                row.className(),
                row.name(),
                row.stamped(),
                row.stillLiveElsewhere() || context.getShips().gainsListing(row.id())))
        .toList();
  }
}
