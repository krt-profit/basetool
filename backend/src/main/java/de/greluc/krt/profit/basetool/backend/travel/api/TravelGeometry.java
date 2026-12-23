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

package de.greluc.krt.profit.basetool.backend.travel.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import org.jetbrains.annotations.NotNull;

/**
 * One state of the starmap's geometry (REQ-TRADE-043). It never changes, so everything computed on
 * one instance rests on the same data; it is safe to share between threads.
 */
public interface TravelGeometry {

  /**
   * Names the data this geometry was built from.
   *
   * @return a digest that is equal exactly for equal data, on every replica
   */
  @NotNull
  String version();

  /**
   * Returns the jump tunnels between the systems.
   *
   * @return the system graph
   */
  @NotNull
  SystemGraph systemGraph();
}
