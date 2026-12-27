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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import lombok.With;
import org.jetbrains.annotations.NotNull;

/**
 * An opened shared route. Nothing in it tells who shares it (REQ-TRADE-087).
 *
 * @param name what the route is called
 * @param code its share code
 * @param sharedAt when it was shared
 * @param job the job that computes it anew and finds the deviations
 */
public record SharedRouteOpened(
    @NotNull String name,
    @Schema(description = "The code without hyphens, as a link to the share carries it.") @NotNull
        String code,
    @NotNull Instant sharedAt,
    @With @NotNull RouteJob job) {

  /**
   * Names the job without the name and the code (REQ-TRADE-089).
   *
   * @return the job's id only
   */
  @Override
  public @NotNull String toString() {
    return "SharedRouteOpened[job=" + job.id() + ", code=***]";
  }
}
