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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The default mounts of an item, from the reduced catalogue's {@code
 * items[].defaultMountEditability} (REQ-P4K-084).
 *
 * @param vehicles the mounts per {@code byVehicle[]} row, in catalogue order
 * @param unknownStates the count fields of the value the import does not know that count at least
 *     one mount, such as a new flag state of a later p4kx
 * @param unreadable whether the catalogue cannot read a cell of the value, so the counts are not
 *     complete and the stored ones stay
 * @param origin the strictest origin of the cell's values, the origin of every count built from
 *     them (REQ-P4K-085)
 */
public record P4kDefaultMounts(
    @NotNull @Unmodifiable List<@Valid P4kVehicleMounts> vehicles,
    @NotNull @Unmodifiable Set<String> unknownStates,
    boolean unreadable,
    @NotNull P4kValueOrigin origin) {

  /**
   * The cell of an {@code items} row the mounts come from, also the field an unknown state names.
   */
  public static final String FIELD = "defaultMountEditability";

  /**
   * Copies both collections.
   *
   * @param vehicles the mounts per vehicle row
   * @param unknownStates the unknown count fields
   * @param unreadable whether a cell cannot be read
   * @param origin the strictest origin of the cell's values
   */
  public P4kDefaultMounts {
    vehicles = List.copyOf(vehicles);
    unknownStates = Set.copyOf(unknownStates);
  }
}
