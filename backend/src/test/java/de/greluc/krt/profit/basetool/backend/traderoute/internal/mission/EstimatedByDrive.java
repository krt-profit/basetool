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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import lombok.experimental.UtilityClass;

/** Stores a route as one whose only estimate is the drive of a ship. */
@UtilityClass
class EstimatedByDrive {

  /**
   * Marks the route of a row, named by its id, as an estimate and takes every reason out of its
   * stops, its legs and the holds of its ships. The placeholder is the table.
   */
  static final String ALONE_IN =
      """
      UPDATE %s
      SET route = jsonb_set(
            regexp_replace(route::text, '"estimates": \\[[^]]*\\]', '"estimates": []', 'g')::jsonb,
            '{estimated}', 'true'),
          ships = replace(ships::text, '"scuEstimated": true', '"scuEstimated": false')::jsonb
      WHERE id = ?
      """;
}
