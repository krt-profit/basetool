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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import lombok.With;

/**
 * How thoroughly a search looks.
 *
 * @param answers how many routes it returns at most, the alternatives included
 * @param finalists how many routes of a convoy with limited cash it plans ship by ship, after each
 *     length
 * @param width how many stop orders of each length it develops further
 * @param climbs how many of them it improves to a local optimum
 * @param pairs how many trades of each kind it adds with both of their stops at once
 */
public record SearchEffort(@With int answers, int finalists, int width, int climbs, int pairs) {

  /** Five answers, found with the effort the quality corpus holds the search to. */
  public static final SearchEffort THOROUGH = new SearchEffort(5, 48, 24, 3, 24);
}
