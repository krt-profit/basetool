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

import de.greluc.krt.profit.basetool.backend.platform.api.PersonMentionSource;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The trade routes' part of the person search: the names of stored routes, and the private note of
 * a saved one, whose text no hit shows (REQ-SEC-060, REQ-TRADE-081).
 */
@Component
public class TradeRouteMentionSource implements PersonMentionSource {

  /** The table of the saved routes. */
  public static final String SAVED_TABLE = "trade_route_saved";

  /** The table of the shared routes. */
  public static final String SHARED_TABLE = "trade_route_shared";

  /** The table of the unit routes. */
  public static final String UNIT_TABLE = "trade_route_unit";

  /** The table of the mission routes. */
  public static final String MISSION_TABLE = "trade_route_mission";

  private static final String RATING_TABLE = "trade_route_stop_rating";

  private static final String AREA = "TRADE_ROUTE";

  @Override
  public @NotNull List<Target> targets() {
    return List.of(
        new Target(AREA, SAVED_TABLE, "name", "id", null),
        Target.withheld(AREA, SAVED_TABLE, "note", "id"),
        new Target(AREA, SHARED_TABLE, "name", "id", null),
        new Target(AREA, UNIT_TABLE, "name", "id", null),
        new Target(AREA, UNIT_TABLE, "note", "id", null),
        new Target(AREA, MISSION_TABLE, "name", "id", null),
        new Target(AREA, MISSION_TABLE, "note", "id", null));
  }

  /**
   * Exempts the stop sequence, which holds terminal names of the catalogue, the data version, and
   * the ids and the client of a stop report.
   *
   * @return the columns
   */
  @Override
  public @NotNull Set<String> exemptColumns() {
    return Set.of(
        SAVED_TABLE + ".title",
        SAVED_TABLE + ".data_version",
        SAVED_TABLE + ".last_open",
        SHARED_TABLE + ".title",
        SHARED_TABLE + ".data_version",
        UNIT_TABLE + ".title",
        UNIT_TABLE + ".data_version",
        MISSION_TABLE + ".title",
        MISSION_TABLE + ".data_version",
        RATING_TABLE + ".rated_object",
        RATING_TABLE + ".origin",
        RATING_TABLE + ".scale",
        RATING_TABLE + ".side");
  }
}
