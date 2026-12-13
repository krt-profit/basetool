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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * The P4K ship match's RSI step (REQ-P4K-083): an RSI ship id an active {@code shipStoreSlugs}
 * binding ties to a record's GUID finds the stored ship type holding that RSI identity, so a ship
 * that becomes flight ready takes its GUID on the row the pledge dataset gave it.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kShipRsiBinding {

  /** The ship types holding an RSI identity bound to a GUID, by that GUID. */
  @NotNull private final Map<UUID, Set<ShipType>> rowsByGuid;

  /**
   * Indexes the bindings of a catalogue against the stored identities.
   *
   * @param bindings the catalogue's {@code shipStoreSlugs} rows
   * @param identities every stored RSI identity
   * @param stored the ship types the match considers
   * @return the index
   */
  @NotNull
  static P4kShipRsiBinding of(
      @NotNull List<P4kShipStoreSlug> bindings,
      @NotNull List<ShipTypeRsiIdentity> identities,
      @NotNull Collection<ShipType> stored) {
    Map<UUID, ShipType> rowsById = new HashMap<>();
    stored.forEach(row -> rowsById.put(row.getId(), row));
    Map<Integer, ShipType> rowsByRsiId = new HashMap<>();
    for (ShipTypeRsiIdentity identity : identities) {
      ShipType row = rowsById.get(identity.getShipTypeId());
      if (row != null) {
        rowsByRsiId.put(identity.getRsiId(), row);
      }
    }
    Map<UUID, Set<ShipType>> rowsByGuid = new HashMap<>();
    for (P4kShipStoreSlug binding : bindings) {
      UUID guid = P4kGuids.parse(binding.shipGuid());
      ShipType row = binding.rsiId() == null ? null : rowsByRsiId.get(binding.rsiId());
      if (binding.isActive() && guid != null && row != null) {
        rowsByGuid.computeIfAbsent(guid, _ -> new HashSet<>()).add(row);
      }
    }
    return new P4kShipRsiBinding(rowsByGuid);
  }

  /**
   * Finds the one ship type an RSI identity bound to a GUID names.
   *
   * @param guid the record's GUID
   * @return the row, empty when no bound identity or identities of several rows name it
   */
  @NotNull
  Optional<ShipType> rowBoundTo(@NotNull UUID guid) {
    Set<ShipType> rows = rowsByGuid.getOrDefault(guid, Set.of());
    return rows.size() == 1 ? Optional.of(rows.iterator().next()) : Optional.empty();
  }
}
