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

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

/**
 * Writes a stored route into the data export without the aggregates: they are the reports of other
 * members and need the check of REQ-TRADE-125.
 */
@UtilityClass
public class ExportedRouteSql {

  private static final String WITHOUT_RATINGS =
      """
      jsonb_set({route}, '{stops}', COALESCE((
          SELECT jsonb_agg(
            (s.stop - 'danger' - 'bugs') || jsonb_build_object(
              'violations', COALESCE(s.stop -> 'violations', '[]'::jsonb) - 'DANGER' - 'BUGS',
              'trades', COALESCE((
                SELECT jsonb_agg(t.trade - 'availability' ORDER BY t.place)
                FROM jsonb_array_elements(s.stop -> 'trades') WITH ORDINALITY AS t(trade, place)),
                '[]'::jsonb))
            ORDER BY s.place)
          FROM jsonb_array_elements({route} -> 'stops') WITH ORDINALITY AS s(stop, place)),
          '[]'::jsonb), false)::text\
      """;

  /**
   * Selects a stored route without the aggregates of its stops and trades and without the
   * violations they caused.
   *
   * @param column the qualified JSON column of the route
   * @return the SQL expression, as text
   */
  @NotNull
  public static String withoutRatings(@NotNull String column) {
    return WITHOUT_RATINGS.replace("{route}", column);
  }
}
