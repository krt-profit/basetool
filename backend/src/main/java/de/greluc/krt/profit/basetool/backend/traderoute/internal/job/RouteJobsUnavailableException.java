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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.kernel.CoreProblemCode;
import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/** The store of the route jobs does not answer, so no job can be started or read. */
public final class RouteJobsUnavailableException extends DomainProblem {

  /**
   * Creates the refusal.
   *
   * @param cause why the store does not answer, for the log only
   */
  public RouteJobsUnavailableException(@NotNull Throwable cause) {
    super("error.traderoute.jobs.unavailable", cause);
  }

  @NotNull
  @Override
  public HttpStatus status() {
    return CoreProblemCode.SERVICE_UNAVAILABLE.status();
  }

  @NotNull
  @Override
  public String code() {
    return CoreProblemCode.SERVICE_UNAVAILABLE.code();
  }

  @NotNull
  @Override
  public String logLabel() {
    return "Route jobs unavailable";
  }
}
