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

import lombok.Getter;
import org.jetbrains.annotations.Nullable;

/** Catalogue slices that have independently recorded external sync attempts. */
public enum SyncAggregate {
  /** One complete source sweep over its independently applied slices. */
  CATALOGUE,
  /** Tradable resources. */
  COMMODITY,
  /** Market prices of tradable resources, stored by a job of their own (REQ-TRADE-002). */
  COMMODITY_PRICE("prices"),
  /** Lowest and highest prices of the last month, read by a job of their own (REQ-TRADE-198). */
  COMMODITY_PRICE_RANGE("price_ranges"),
  /** Spacecraft and ground vehicles. */
  SHIP_TYPE,
  /** Player equipment and other game items. */
  GAME_ITEM,
  /** Crafting recipes. */
  BLUEPRINT,
  /** In-universe equipment manufacturers. */
  MANUFACTURER,
  /** Star-system reference catalogue. */
  STAR_SYSTEM,
  /** In-universe factions. */
  FACTION,
  /** Legal jurisdictions. */
  JURISDICTION,
  /** Planet reference catalogue. */
  PLANET,
  /** Moon reference catalogue. */
  MOON,
  /** Orbital location catalogue. */
  ORBIT,
  /** Jump tunnels between gateway orbits, the system graph (REQ-TRADE-028). */
  JUMP_POINT("jump_points"),
  /** Orbit-to-orbit distances, the fallback of a leg without positions (REQ-TRADE-010). */
  ORBIT_DISTANCE("distances"),
  /** City reference catalogue. */
  CITY,
  /** Outpost reference catalogue. */
  OUTPOST,
  /** Points of interest. */
  POI,
  /** Space-station catalogue. */
  SPACE_STATION,
  /** Trade and service terminals. */
  TERMINAL,
  /** Upstream item categories. */
  CATEGORY,
  /** Market prices of game items. */
  ITEM_PRICE,
  /** Refinery processing methods. */
  REFINING_METHOD,
  /** Refinery yield matrix. */
  REFINERY_YIELD,
  /** The RSI article's loaner matrix, read as kept revisions (REQ-HANGAR-023). */
  LOANER_MATRIX;

  /** The job named in the audit summary of its runs, or {@code null} for a slice of a sweep. */
  @Getter private final @Nullable String job;

  SyncAggregate() {
    this(null);
  }

  SyncAggregate(@Nullable String job) {
    this.job = job;
  }
}
