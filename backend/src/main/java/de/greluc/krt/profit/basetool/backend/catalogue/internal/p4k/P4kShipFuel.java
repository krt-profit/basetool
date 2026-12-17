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

import org.jetbrains.annotations.NotNull;

/**
 * A ship's fuel capacity, summed by the import over the fuel tanks of its default loadout, as the
 * catalogue states no total (REQ-P4K-031).
 *
 * @param hydrogenScu the capacity of its hydrogen fuel tanks in SCU; absent when unknown or when
 *     the loadout mounts none
 * @param quantumScu the capacity of its quantum fuel tanks in SCU; absent when unknown or when the
 *     loadout mounts none
 */
public record P4kShipFuel(
    @NotNull P4kSourced<Double> hydrogenScu, @NotNull P4kSourced<Double> quantumScu) {

  /** The fuel of a ship whose capacity the import did not derive. */
  public static final P4kShipFuel UNSTATED =
      new P4kShipFuel(P4kSourced.absent(), P4kSourced.absent());
}
