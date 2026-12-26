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

import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads and writes the starmap link of the nine UEX location tables (REQ-P4K-035). The link columns
 * are not mapped on the UEX entities, so a UEX sync saving an entity never overwrites a link; only
 * these statements write them.
 */
@Component
@RequiredArgsConstructor
public class StarmapPlaceRows {

  private final EntityManager entityManager;

  /**
   * Reads every row of one table.
   *
   * @param kind the table
   * @return its rows
   */
  @NotNull
  public List<StarmapPlaceRow> rows(@NotNull StarmapPlaceKind kind) {
    return read(kind, "", Map.of());
  }

  /**
   * Reads some rows of one table.
   *
   * @param kind the table
   * @param ids the rows
   * @return those that exist
   */
  @NotNull
  List<StarmapPlaceRow> rows(@NotNull StarmapPlaceKind kind, @NotNull Collection<UUID> ids) {
    return read(
        kind, " WHERE id = ANY(CAST(:ids AS UUID[]))", Map.of("ids", UuidArrayLiteral.of(ids)));
  }

  /**
   * Reads the rows of one table that are linked to an object.
   *
   * @param kind the table
   * @param objectId the starmap object
   * @return the rows
   */
  @NotNull
  List<StarmapPlaceRow> rowsAt(@NotNull StarmapPlaceKind kind, @NotNull UUID objectId) {
    return read(kind, " WHERE starmap_object_id = :objectId", Map.of("objectId", objectId));
  }

  /**
   * Reads the rows of one table that have a link.
   *
   * @param kind the table
   * @return the rows
   */
  @NotNull
  List<StarmapPlaceRow> linkedRows(@NotNull StarmapPlaceKind kind) {
    return read(kind, " WHERE starmap_object_id IS NOT NULL", Map.of());
  }

  /**
   * Reads the rows of one table that have no link.
   *
   * @param kind the table
   * @return the rows
   */
  @NotNull
  List<StarmapPlaceRow> unlinkedRows(@NotNull StarmapPlaceKind kind) {
    return read(kind, " WHERE starmap_object_id IS NULL", Map.of());
  }

  /**
   * Reads one row.
   *
   * @param kind the table
   * @param id the row
   * @return the row, if it exists
   */
  @NotNull
  public Optional<StarmapPlaceRow> row(@NotNull StarmapPlaceKind kind, @NotNull UUID id) {
    return read(kind, " WHERE id = :id", Map.of("id", id)).stream().findFirst();
  }

  @NotNull
  private List<StarmapPlaceRow> read(
      @NotNull StarmapPlaceKind kind,
      @NotNull String condition,
      @NotNull Map<String, Object> parameters) {
    Query query = entityManager.createNativeQuery(kind.rowsQuery() + condition);
    parameters.forEach(query::setParameter);
    List<?> tuples = query.getResultList();
    return tuples.stream().map(t -> StarmapPlaceRow.of(kind, (Object[]) t)).toList();
  }

  /**
   * Writes an APPLY's links of a table's rows in one statement, leaving every row an admin linked.
   *
   * @param kind the table
   * @param links the linked object of each row, {@code null} to unlink it
   */
  public void autoLink(@NotNull StarmapPlaceKind kind, @NotNull Map<UUID, UUID> links) {
    if (links.isEmpty()) {
      return;
    }
    entityManager
        .createNativeQuery(kind.autoLinkStatement())
        .setParameter("ids", UuidArrayLiteral.of(links.keySet()))
        .setParameter("objectIds", UuidArrayLiteral.of(new ArrayList<>(links.values())))
        .executeUpdate();
  }

  /**
   * Writes an admin's link of a row when it still holds the link the admin saw.
   *
   * @param kind the table
   * @param id the row
   * @param objectId the new link, or {@code null}
   * @param manual whether the link is the admin's ({@code false} hands it back to the import)
   * @param expectedObjectId the link the admin saw
   * @param expectedManual the manual flag the admin saw
   * @return {@code true} when the row held that link and was written
   */
  public boolean manualLink(
      @NotNull StarmapPlaceKind kind,
      @NotNull UUID id,
      @Nullable UUID objectId,
      boolean manual,
      @Nullable UUID expectedObjectId,
      boolean expectedManual) {
    return entityManager
            .createNativeQuery(kind.manualLinkStatement())
            .setParameter("objectId", objectId == null ? null : objectId.toString())
            .setParameter("manual", manual)
            .setParameter("id", id)
            .setParameter("expectedManual", expectedManual)
            .setParameter(
                "expectedObjectId", expectedObjectId == null ? null : expectedObjectId.toString())
            .executeUpdate()
        == 1;
  }

  /**
   * Notes which rows of a table a complete UEX feed contained.
   *
   * @param kind the table, one whose rows a storage place references
   * @param uexIds the UEX ids of the feed
   */
  public void noteReported(@NotNull StarmapPlaceKind kind, @NotNull Collection<Integer> uexIds) {
    entityManager
        .createNativeQuery(kind.reportedStatement())
        .setParameter(
            "uexIds",
            uexIds.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}")))
        .executeUpdate();
  }
}
