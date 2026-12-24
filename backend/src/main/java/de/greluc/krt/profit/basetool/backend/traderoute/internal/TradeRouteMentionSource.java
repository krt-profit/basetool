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
 * The trade routes' part of the person search: the name of a saved route, and its private note,
 * whose text no hit shows (REQ-SEC-060, REQ-TRADE-081).
 */
@Component
public class TradeRouteMentionSource implements PersonMentionSource {

  /** The table of the saved routes. */
  public static final String SAVED_TABLE = "trade_route_saved";

  private static final String AREA = "TRADE_ROUTE";

  @Override
  public @NotNull List<Target> targets() {
    return List.of(
        new Target(AREA, SAVED_TABLE, "name", "id", null),
        Target.withheld(AREA, SAVED_TABLE, "note", "id"));
  }

  /**
   * Exempts the stop sequence, which holds terminal names of the catalogue, and the data version.
   *
   * @return the two columns
   */
  @Override
  public @NotNull Set<String> exemptColumns() {
    return Set.of(
        SAVED_TABLE + ".title", SAVED_TABLE + ".data_version", SAVED_TABLE + ".last_open");
  }
}
