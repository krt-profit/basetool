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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.ABSENT;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.component;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.node.ObjectNode;

/** Builds the power pools of a ship for the import tests. */
final class P4kPowerPoolFixtures {

  /** The dataset of the resource networks. */
  static final String NETWORKS = "declarations.resourceNetworkLinks";

  /** Non-instantiable holder of static helpers. */
  private P4kPowerPoolFixtures() {}

  /**
   * Gives a ship a resource network with one power pool.
   *
   * @param root the catalogue tree
   * @param ship the ship's GUID
   * @param kind the pool's source type
   */
  static void addNetwork(@NotNull ObjectNode root, @NotNull UUID ship, @NotNull String kind) {
    String pool =
        cell(
            object(
                "sourceType",
                text(kind),
                "itemType",
                text("WeaponGun"),
                "poolSize",
                cell("4"),
                "maxItemCount",
                ABSENT));
    P4kReducedRecords.rows(root, NETWORKS)
        .add(
            component(
                ship.toString(),
                0,
                "resourceNetworkPowerPools",
                cell(
                    object(
                        "maxDefaultDistribution",
                        cell("false"),
                        "itemPools",
                        cell("[" + pool + "]")))));
  }
}
