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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipManufacturerWords;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The ship types as the run's ship match and sweep leave them, which a preview does not write
 * (REQ-P4K-007): the stored rows and those the run creates, each with the GUID, the name and the
 * retirement the run gives it.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kPledgeShips {

  /** The stored rows without those the run merged away, and those a preview created, with an id. */
  @Getter @NotNull @Unmodifiable private final List<ShipType> rows;

  /** The rows the run matched or created, by GUID. */
  @NotNull @Unmodifiable private final Map<UUID, P4kKeyedRow> stamped;

  /** The GUIDs whose rows the run's sweep marks as gone. */
  @NotNull @Unmodifiable private final Set<UUID> vanished;

  @NotNull private final P4kImportContext context;

  /**
   * Collects the ship types of a run whose ships are matched and swept. A row a preview created
   * gets an id of its own, which nothing outside the run sees.
   *
   * @param stored every stored ship type
   * @param context the run
   * @return the ship types
   */
  @NotNull
  static P4kPledgeShips of(@NotNull List<ShipType> stored, @NotNull P4kImportContext context) {
    Map<UUID, P4kKeyedRow> stamped = context.stampedRows(P4kKind.SHIP);
    List<ShipType> rows = new ArrayList<>(stored);
    rows.removeIf(row -> context.isMergedAway(P4kKind.SHIP, row.getId()));
    for (P4kKeyedRow row : stamped.values()) {
      if (row instanceof ShipType created && created.getId() == null) {
        created.setId(UUID.randomUUID());
        rows.add(created);
      }
    }
    return new P4kPledgeShips(
        List.copyOf(rows), stamped, context.getReport().vanishedGuids(P4kKind.SHIP), context);
  }

  /**
   * Returns the P4K GUID a row holds after the run.
   *
   * @param row the row
   * @return the GUID, or {@code null}
   */
  @Nullable
  UUID guid(@NotNull ShipType row) {
    return context.p4kUuid(P4kKind.SHIP, row);
  }

  /**
   * Returns the name a row holds after the run.
   *
   * @param row the row
   * @return the name
   */
  @NotNull
  String name(@NotNull ShipType row) {
    return Objects.requireNonNullElseGet(
        context.key(P4kKind.SHIP, row, P4kRowKey.NAME, ShipType::getName), row::getName);
  }

  /**
   * Returns the manufacturer words of the rows, by the names their manufacturers hold after the
   * run.
   *
   * @return the words
   */
  @NotNull
  ShipManufacturerWords manufacturerWords() {
    return context.getShips().manufacturerWords(rows);
  }

  /**
   * Whether a source other than the P4K and the pledge dataset lists a row after the run: the
   * loaner matrix, UEX or the SC Wiki.
   *
   * @param row the row
   * @return {@code true} with a matrix mark or a live listing
   */
  boolean isListedElsewhere(@NotNull ShipType row) {
    return context.getShips().isGrantingLoaners(row)
        || (row.getUexVehicleId() != null && row.getUexDeletedAt() == null)
        || (row.getScwikiSyncedAt() != null && row.getScwikiDeletedAt() == null)
        || context.getShips().gainsListing(row.getId());
  }

  /**
   * Whether a row is retired after the run (REQ-P4K-013): hidden, or gone from the game and not
   * listed again by this run's catalogue.
   *
   * @param row the row
   * @return {@code true} for a retired row
   */
  boolean isRetired(@NotNull ShipType row) {
    if (row.getP4kHiddenAt() != null || context.isRetired(P4kKind.SHIP, row.getId())) {
      return true;
    }
    UUID guid = guid(row);
    return guid == null
        ? row.getP4kDeletedAt() != null
        : vanished.contains(guid)
            || (row.getP4kDeletedAt() != null && !Objects.equals(stamped.get(guid), row));
  }
}
