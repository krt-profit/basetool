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
 * The freight capacity of a ship (REQ-P4K-031): the cargo grids of its default loadout without the
 * ones it uses for mined ore only.
 *
 * @param scu the capacity in SCU, absent while the total is incomplete
 * @param complete whether the catalogue states the total complete
 */
public record P4kShipFreight(
    @NotNull P4kSourced<Double> scu, @NotNull P4kSourced<Boolean> complete) {

  /** The freight of a ship the catalogue states no base facts for. */
  public static final P4kShipFreight UNSTATED =
      new P4kShipFreight(P4kSourced.absent(), P4kSourced.absent());
}
