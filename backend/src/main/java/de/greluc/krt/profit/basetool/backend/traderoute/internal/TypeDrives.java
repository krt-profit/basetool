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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Lets ships fly their type's own drive in a copy for a member who may not see their loadouts
 * (REQ-TRADE-105).
 */
@Component
@RequiredArgsConstructor
public class TypeDrives {

  private final ShipDrives shipDrives;

  /**
   * Replaces the drives of some ships by those of their types; what they carry stays.
   *
   * @param entries one entry per ship, each with its type
   * @param concealed the positions of the ships whose drive is replaced
   * @return the entries in the same order
   */
  @NotNull
  @Unmodifiable
  public List<RouteShipEntry> insteadOf(
      @NotNull List<RouteShipEntry> entries, @NotNull Set<Integer> concealed) {
    if (concealed.isEmpty()) {
      return List.copyOf(entries);
    }
    List<ShipDrive> drives =
        shipDrives.effectiveOf(
            entries.stream()
                .map(entry ->
                    new ShipDriveQuery(Objects.requireNonNull(entry.shipTypeId()), null, null))
                .toList());
    return IntStream.range(0, entries.size())
        .mapToObj(position -> {
          RouteShipEntry entry = entries.get(position);
          RouteShipValues values = entry.values();
          return values == null || !concealed.contains(position)
              ? entry
              : entry.withValues(values.withDrive(known(drives.get(position))));
        })
        .toList();
  }

  @Nullable
  private static RouteShipDrive known(@NotNull ShipDrive drive) {
    return drive instanceof ShipDrive.Known known ? RouteShipDrive.of(known) : null;
  }
}
