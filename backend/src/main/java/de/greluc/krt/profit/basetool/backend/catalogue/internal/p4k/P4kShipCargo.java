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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the cargo grids of a ship's default loadout hold besides the normal cargo (REQ-P4K-031).
 *
 * @param freightComplete whether the catalogue states the normal cargo complete, or {@code null}
 *     when it cannot be told
 * @param installedScu the capacity in SCU of every mounted grid together, whatever its purpose;
 *     absent while the total is incomplete
 * @param craftingScu the storage in SCU of workbenches and fabricators, absent while incomplete
 * @param miningScu the storage in SCU of mined material, absent while incomplete
 * @param mounts the grids the ship mounts, without a value when the catalogue does not tell them
 *     all
 */
public record P4kShipCargo(
    @Nullable Boolean freightComplete,
    @NotNull P4kSourced<Double> installedScu,
    @NotNull P4kSourced<Double> craftingScu,
    @NotNull P4kSourced<Double> miningScu,
    @NotNull P4kSourced<List<P4kCargoMount>> mounts) {

  /** The cargo of a ship the catalogue states no base facts for. */
  public static final P4kShipCargo UNSTATED =
      new P4kShipCargo(
          null,
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.missing(P4kGap.UNKNOWN));
}
