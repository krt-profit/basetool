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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The rows of one kind by P4K GUID, for the catalogue's references between kinds (paint ships,
 * loadout ports): every row that holds a GUID, overlaid with the rows the run matched or created,
 * so a preview resolves a match it has not written and a row it would create (REQ-P4K-007).
 */
final class P4kRowIds {

  /** The row id per P4K GUID. */
  private final Map<UUID, UUID> idByGuid;

  /** The P4K GUID per row id. */
  private final Map<UUID, UUID> guidById = new HashMap<>();

  /** The ids of the rows that carry an earlier sweep's stamp and that the run does not match. */
  private final Set<UUID> stillStamped;

  /**
   * Wraps a filled index.
   *
   * @param idByGuid the row id per P4K GUID
   * @param stillStamped the ids of the stamped rows the run does not match
   */
  private P4kRowIds(@NotNull Map<UUID, UUID> idByGuid, @NotNull Set<UUID> stillStamped) {
    this.idByGuid = idByGuid;
    this.stillStamped = stillStamped;
    idByGuid.forEach((guid, id) -> guidById.put(id, guid));
  }

  /**
   * Returns the index of a kind; call it after the kind's reconciler, inside the run's transaction.
   * The run reads it once and hands every later caller the same index, since no later step adds a
   * row of that kind.
   *
   * @param entityManager the run's entity manager
   * @param kind the kind
   * @param context the run
   * @return the index
   */
  @NotNull
  static P4kRowIds load(
      @NotNull EntityManager entityManager,
      @NotNull P4kKind kind,
      @NotNull P4kImportContext context) {
    return context.rowIds(kind, _ -> read(entityManager, kind, context));
  }

  /**
   * Reads the index of a kind: one query, overlaid with the run's matches.
   *
   * @param entityManager the run's entity manager
   * @param kind the kind
   * @param context the run
   * @return the index
   */
  @NotNull
  private static P4kRowIds read(
      @NotNull EntityManager entityManager,
      @NotNull P4kKind kind,
      @NotNull P4kImportContext context) {
    Map<UUID, UUID> idByGuid = new HashMap<>();
    Set<UUID> stillStamped = new HashSet<>();
    Map<UUID, P4kKeyedRow> stamped = context.stampedRows(kind);
    Set<UUID> updatedRows =
        stamped.values().stream()
            .map(P4kKeyedRow::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
    P4kKnownRows.read(entityManager, P4kSweepTarget.of(kind).knownRowsQuery(), kind, context)
        .stream()
        .filter(row -> !updatedRows.contains(row.id()))
        .forEach(row -> {
          idByGuid.put(row.guid(), row.id());
          if (row.stamped()) {
            stillStamped.add(row.id());
          }
        });
    stamped.forEach((guid, row) -> {
      UUID id = row.getId();
      if (id == null && !context.isApply()) {
        id = context.p4kUuid(kind, row);
      }
      if (id != null) {
        idByGuid.put(guid, id);
      }
    });
    return new P4kRowIds(idByGuid, stillStamped);
  }

  /**
   * Returns the row of a GUID.
   *
   * @param guid the GUID text, or {@code null}
   * @return the row id, the P4K GUID for a row a preview would create, or {@code null} when no row
   *     holds the GUID
   */
  @Nullable
  UUID id(@Nullable String guid) {
    UUID parsed = P4kGuids.parse(guid);
    return parsed == null ? null : idByGuid.get(parsed);
  }

  /**
   * Names a row for the report, in a preview as in an APPLY.
   *
   * @param id the row id
   * @return the row's P4K GUID, or the id of a row that holds none
   */
  @NotNull
  String label(@NotNull UUID id) {
    return guidById.getOrDefault(id, id).toString();
  }

  /**
   * Whether an earlier sweep stamped a row as gone and the run does not match it. The catalogue may
   * list the row's GUID all the same: a record held for review matches no row.
   *
   * @param id the row id
   * @return {@code true} for a row that stays stamped
   */
  boolean isStillStamped(@NotNull UUID id) {
    return stillStamped.contains(id);
  }
}
