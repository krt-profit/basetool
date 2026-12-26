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

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A column that names a starmap object by its id. {@code location.id} is none of them: a storage
 * place keeps its id whatever object it stands for (REQ-P4K-115).
 *
 * @param table the table
 * @param column the column
 * @param trait what the table keeps beside the column
 */
record StarmapObjectReference(@NotNull String table, @NotNull String column, @NotNull Trait trait) {

  /** The link column of the UEX tables and of the tables that hang data on an object. */
  private static final String LINK = "starmap_object_id";

  /** What a table keeps beside its reference. */
  enum Trait {

    /** Nothing: no entity maps the column. */
    PLAIN,

    /** One row per object at most, so a row moves only onto an object without one. */
    UNIQUE,

    /** An optimistic-lock version. */
    VERSIONED,

    /** An optimistic-lock version and the origin of the referenced id (REQ-P4K-085). */
    ATTESTED
  }

  /**
   * Lists every column that names a starmap object.
   *
   * @return the references
   */
  @NotNull
  @Unmodifiable
  static List<StarmapObjectReference> all() {
    List<StarmapObjectReference> references = new ArrayList<>();
    for (StarmapPlaceKind kind : StarmapPlaceKind.values()) {
      references.add(new StarmapObjectReference(kind.getTable(), LINK, Trait.PLAIN));
    }
    references.add(new StarmapObjectReference("starmap_object", "parent_id", Trait.ATTESTED));
    references.add(
        new StarmapObjectReference("starmap_object", "storage_inventory_id", Trait.ATTESTED));
    references.add(new StarmapObjectReference("shop", LINK, Trait.ATTESTED));
    references.add(
        new StarmapObjectReference("starmap_object_redirect", "canonical_id", Trait.VERSIONED));
    references.add(
        new StarmapObjectReference("starmap_storage_proposal_dismissal", LINK, Trait.UNIQUE));
    return List.copyOf(references);
  }

  /**
   * The native statement that points the column's rows from some objects at others, all at once, so
   * two objects can trade their references.
   *
   * @return the statement with the parameters {@code ids} and {@code targets}, two {@code uuid[]}
   *     literals of one length, and for an attested column {@code digests} and {@code
   *     targetDigests}, two {@code text[]} literals of the same length
   */
  @Contract(pure = true)
  @NotNull
  String repointStatement() {
    StringBuilder sql = new StringBuilder("UPDATE ").append(table).append(" t SET ").append(column);
    sql.append(" = m.target");
    if (trait == Trait.VERSIONED || trait == Trait.ATTESTED) {
      sql.append(", version = t.version + 1, updated_at = CURRENT_TIMESTAMP");
    }
    if (isAttested()) {
      String digest = "'{" + column + ",digest}'";
      sql.append(", p4k_value_origins = CASE WHEN t.p4k_value_origins #>> ")
          .append(digest)
          .append(" = m.digest THEN jsonb_set(t.p4k_value_origins, ")
          .append(digest)
          .append(", to_jsonb(m.target_digest)) ELSE t.p4k_value_origins END")
          .append(" FROM unnest(CAST(:ids AS UUID[]), CAST(:targets AS UUID[]),")
          .append(" CAST(:digests AS TEXT[]), CAST(:targetDigests AS TEXT[]))")
          .append(" AS m(id, target, digest, target_digest)");
    } else {
      sql.append(" FROM unnest(CAST(:ids AS UUID[]), CAST(:targets AS UUID[])) AS m(id, target)");
    }
    sql.append(" WHERE t.").append(column).append(" = m.id");
    if (trait == Trait.UNIQUE) {
      sql.append(" AND NOT EXISTS (SELECT 1 FROM ")
          .append(table)
          .append(" held WHERE held.")
          .append(column)
          .append(" = m.target)");
    }
    return sql.toString();
  }

  /**
   * Whether the table attests the origin of the referenced id.
   *
   * @return {@code true} for an attested column
   */
  boolean isAttested() {
    return trait == Trait.ATTESTED;
  }
}
