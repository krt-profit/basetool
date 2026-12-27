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

package de.greluc.krt.profit.basetool.backend.support;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import java.util.List;
import java.util.Optional;

/** Handlers outside the route tool's module that do and do not deal with its types. */
public class AnotherModule {

  /**
   * Has nothing of the route tool in its signature.
   *
   * @return nothing
   */
  public String other() {
    return "";
  }

  /**
   * Answers with a type of the tool inside a record and a generic type.
   *
   * @return nothing
   */
  public Optional<Plan> answersWithARoute() {
    return Optional.empty();
  }

  /**
   * Takes a type of the tool.
   *
   * @param request the type
   */
  public void takesARoute(RouteRequest request) {}

  /**
   * Holds a type of the tool.
   *
   * @param jobs the type
   */
  public record Plan(List<RouteJob> jobs) {}
}
