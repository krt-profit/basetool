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

package de.greluc.krt.profit.basetool.architecture.fixtures.security;

import java.util.function.Supplier;

/** Hands the widened scope on by a method reference. */
public class ReferringScopeReader {

  private final ScopeFixture scope = new ScopeFixture();

  /**
   * Hands the scope on.
   *
   * @return the read of the scope
   */
  public Supplier<String> read() {
    return scope::currentUnitOverviewScope;
  }
}
