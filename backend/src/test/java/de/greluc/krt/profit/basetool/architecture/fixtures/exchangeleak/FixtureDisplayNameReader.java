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

package de.greluc.krt.profit.basetool.architecture.fixtures.exchangeleak;

/** A display-name reader that reads its English name and, wrongly, other game texts. */
public class FixtureDisplayNameReader {

  /**
   * Reads the English display name, the one game text the rule allows.
   *
   * @param entry the entry
   * @return its English name
   */
  public String name(FixtureNamedEntry entry) {
    return entry.getName();
  }

  /**
   * Reads the German name and the description, which the rule forbids.
   *
   * @param entry the entry
   * @return both texts joined
   */
  public String leak(FixtureNamedEntry entry) {
    return entry.getNameDe() + entry.getDescription();
  }
}
